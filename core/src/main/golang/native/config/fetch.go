package config

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	U "net/url"
	"os"
	P "path"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"cfa/native/app"
	"cfa/native/chanx"
	"cfa/native/common/safego"
	budgets "cfa/native/config/budget"
	"cfa/native/config/delivery"
	"cfa/native/config/localproviders"
	"cfa/native/config/logo"
	"cfa/native/config/panel"
	"cfa/native/config/sentinel"

	"github.com/metacubex/mihomo/adapter/provider"
	clashHttp "github.com/metacubex/mihomo/component/http"
	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
	RB "github.com/metacubex/mihomo/rules/bundle"
)

type Status struct {
	Action            string   `json:"action"`
	Args              []string `json:"args"`
	Progress          int      `json:"progress"`
	MaxProgress       int      `json:"max"`
	SubUpload         *int64   `json:"subUpload,omitempty"`
	SubDownload       *int64   `json:"subDownload,omitempty"`
	SubTotal          *int64   `json:"subTotal,omitempty"`
	SubExpire         *int64   `json:"subExpire,omitempty"`
	SubUpdateInterval *int64   `json:"subUpdateInterval,omitempty"`
}

var errDeviceRefused = errors.New("the panel refused this device")

type fetchHeader struct {
	SubscriptionUserInfo  string
	ProfileUpdateInterval string
	Raw                   map[string][]string
}

func fetchHeaderOf(raw map[string][]string) fetchHeader {
	header := http.Header(raw)

	return fetchHeader{
		SubscriptionUserInfo:  header.Get("subscription-userinfo"),
		ProfileUpdateInterval: header.Get("profile-update-interval"),
		Raw:                   raw,
	}
}

const directOutbound = "DIRECT"

func refusedByRedirectPolicy(err error) bool {
	return errors.Is(err, clashHttp.ErrRedirectDowngrade) || errors.Is(err, clashHttp.ErrTooManyRedirects)
}

const (
	fetchTimeout      = 60 * time.Second
	fetchQuickTimeout = 30 * time.Second
	providerTimeout   = 30 * time.Second
	prefetchBudget    = 20 * time.Second
	providerParallel  = 4
	configRejected    = "clod-config-rejected"
	providerPartsDir  = "provider-parts"
	stalePartAge      = 10 * time.Minute
)

func userAgent() string {
	return "ClodClash/" + app.VersionName() + " (Android)"
}

func subscriptionHeaders(device bool) http.Header {
	header := http.Header{
		"User-Agent": {userAgent()},
		"Accept":     {"*/*"},
	}

	if !device {
		return header
	}

	for name, value := range app.DeviceHeaders() {
		header.Set(name, value)
	}

	return header
}

type addressWindow struct {
	tunnel   time.Duration
	deadline time.Time
}

func openAddressWindow(budget *budgets.Budget, limit time.Duration, device bool) (addressWindow, bool) {
	now := time.Now()

	window, ok := budget.Window(now, limit)
	if !ok {
		return addressWindow{}, false
	}

	tunnel := window
	if device {
		tunnel = budgets.TunnelShare(window)
	}

	return addressWindow{tunnel: tunnel, deadline: now.Add(window)}, true
}

type roundBudget struct {
	budget   *budgets.Budget
	deadline time.Time
	cancels  []context.CancelFunc
}

func (b *roundBudget) start() (context.Context, bool) {
	limit, ok := b.budget.DirectWindow(time.Now(), b.deadline, 0)
	if !ok {
		return nil, false
	}

	ctx, cancel := context.WithTimeout(context.Background(), budgets.TunnelShare(limit))

	b.cancels = append(b.cancels, cancel)

	return ctx, true
}

func (b *roundBudget) close() {
	for _, cancel := range b.cancels {
		cancel()
	}
}

type directBudget struct {
	budget   *budgets.Budget
	deadline time.Time
	reserved bool
	cancels  []context.CancelFunc
}

// refused — через туннель сервер достижим, но отказали или оборвали: глухой
// прямой путь не должен съедать время следующего обмена (budgets.Detour).
func (b *directBudget) start(refused bool) (context.Context, bool) {
	minimum := time.Duration(0)
	if !b.reserved {
		minimum = budgets.DirectReserve
	}

	limit, ok := b.budget.DirectWindow(time.Now(), b.deadline, minimum)
	if !ok {
		return nil, false
	}

	b.reserved = true

	ctx, cancel := context.WithTimeout(context.Background(), budgets.Detour(limit, refused))

	b.cancels = append(b.cancels, cancel)

	return ctx, true
}

func (b *directBudget) close() {
	for _, cancel := range b.cancels {
		cancel()
	}
}

func openUrl(ctx context.Context, direct *directBudget, url string, device bool) (io.ReadCloser, fetchHeader, error) {
	options := []clashHttp.Option{}
	bypassed := false

	if device && keptOutOfTunnel(url) {
		if ctxDirect, ok := direct.start(false); ok {
			log.Infoln("The rules of the profile keep the subscription address out of the tunnel, requesting it directly")

			ctx = ctxDirect
			options = append(options, clashHttp.WithSpecialProxy(directOutbound))
			bypassed = true
		}
	}

	response, err := clashHttp.HttpRequest(ctx, url, http.MethodGet, subscriptionHeaders(device), nil, options...)

	if err != nil && device && !bypassed && !refusedByRedirectPolicy(err) {
		tunnelErr := err

		direct, ok := direct.start(false)
		if !ok {
			log.Warnln("Subscription request failed through the tunnel (%s), no time left for a direct retry", tunnelErr.Error())

			return nil, fetchHeader{}, tunnelErr
		}

		log.Warnln("Subscription request failed through the tunnel (%s), retrying directly", tunnelErr.Error())

		response, err = clashHttp.HttpRequest(
			direct,
			url,
			http.MethodGet,
			subscriptionHeaders(device),
			nil,
			clashHttp.WithSpecialProxy(directOutbound),
		)

		if err != nil {
			log.Warnln("Subscription direct retry failed as well (%s)", err.Error())

			return nil, fetchHeader{}, tunnelErr
		}
	}

	if err != nil {
		return nil, fetchHeader{}, err
	}

	if device && response.Request != nil {
		warnOnForeignRedirect(url, response.Request.URL)
	}

	if response.StatusCode < 200 || response.StatusCode >= 300 {
		_ = response.Body.Close()

		return nil, fetchHeader{}, fmt.Errorf("server answered with status %d", response.StatusCode)
	}

	header := fetchHeaderOf(response.Header)

	body := io.ReadCloser(response.Body)

	if device {
		guarded, err := delivery.Guard(response.Body)
		if err != nil {
			_ = response.Body.Close()

			if panel.RefusesDevice(header.Raw) {
				return nil, header, errDeviceRefused
			}

			return nil, fetchHeader{}, err
		}

		body = guarded
	}

	return body, header, nil
}

func fetchConfig(url *U.URL, file string, secure bool, budget *budgets.Budget, limit time.Duration) (fetchHeader, error) {
	if !secure || (url.Scheme != "http" && url.Scheme != "https") {
		return fetch(url, file, true, budget, limit)
	}

	window, ok := openAddressWindow(budget, limit, true)
	if !ok {
		return fetchHeader{}, chanx.Silence(errFetchBudget)
	}

	rounds := &roundBudget{budget: budget, deadline: window.deadline}
	defer rounds.close()

	direct := &directBudget{budget: budget, deadline: window.deadline}
	defer direct.close()

	reader, header, err := openUrlSecure(rounds, url.String(), P.Dir(file), direct)
	if errors.Is(err, errDeviceRefused) {
		return header, err
	}
	if err != nil {
		return fetchHeader{}, err
	}

	defer reader.Close()

	return header, refusedOnFailure(header, writeFile(file, reader))
}

func refusedOnFailure(header fetchHeader, err error) error {
	if err != nil && panel.RefusesDevice(header.Raw) {
		return errDeviceRefused
	}

	return err
}

func hostOf(url *U.URL) string {
	host := url.Hostname()
	port := url.Port()

	if port == "" || (url.Scheme == "http" && port == "80") || (url.Scheme == "https" && port == "443") {
		return host
	}

	return host + ":" + port
}

func warnOnForeignRedirect(requested string, final *U.URL) {
	if final == nil {
		return
	}

	source, err := U.Parse(requested)
	if err != nil {
		return
	}

	if !strings.EqualFold(hostOf(final), hostOf(source)) {
		log.Warnln("Subscription redirected from %s to %s, device headers followed the redirect", source.Host, final.Host)
	}
}

var errFetchBudget = errors.New("time budget for the update is exhausted")

func fetch(url *U.URL, file string, device bool, budget *budgets.Budget, limit time.Duration) (fetchHeader, error) {
	window, ok := openAddressWindow(budget, limit, device)
	if !ok {
		return fetchHeader{}, errFetchBudget
	}

	ctx, cancel := context.WithTimeout(context.Background(), window.tunnel)
	defer cancel()

	direct := &directBudget{budget: budget, deadline: window.deadline}
	defer direct.close()

	var reader io.ReadCloser
	var header fetchHeader
	var err error

	switch url.Scheme {
	case "http", "https":
		reader, header, err = openUrl(ctx, direct, url.String(), device)
	case "content":
		reader, err = app.OpenContent(url.String())
	default:
		err = fmt.Errorf("unsupported scheme %s of %s", url.Scheme, url)
	}

	if errors.Is(err, errDeviceRefused) {
		return header, err
	}

	if err != nil {
		return fetchHeader{}, err
	}

	defer reader.Close()

	err = writeFile(file, reader)
	if device {
		err = refusedOnFailure(header, err)
	}

	return header, err
}

// previousSuffix — прежний config.yaml на время загрузки; убирается в её конце.
const previousSuffix = ".previous"

func writeRefusedConfig(file string, previousFile string) error {
	previous, _ := os.ReadFile(previousFile)

	return writeFile(file, strings.NewReader(string(sentinel.Refused(previous))))
}

const maxDownloadBytes = 32 << 20

func writeFile(file string, reader io.Reader) error {
	_ = os.MkdirAll(P.Dir(file), 0700)

	f, err := os.OpenFile(file, os.O_WRONLY|os.O_TRUNC|os.O_CREATE, 0600)
	if err != nil {
		return err
	}

	defer f.Close()

	written, err := io.Copy(f, io.LimitReader(reader, maxDownloadBytes+1))
	if err == nil && written > maxDownloadBytes {
		err = fmt.Errorf("response larger than %d bytes", maxDownloadBytes)
	}

	if err != nil {
		_ = os.Remove(file)
	}

	return err
}

func parseProfileUpdateInterval(value string) (int64, bool) {
	hours, err := strconv.ParseInt(strings.TrimSpace(value), 10, 64)
	if err != nil {
		return 0, false
	}

	if hours <= 0 {
		return 0, true
	}

	interval := time.Duration(hours) * time.Hour
	if interval < 15*time.Minute {
		interval = 15 * time.Minute
	}

	return int64(interval / time.Millisecond), true
}

func reportSubscriptionInfo(header fetchHeader, reportStatus func(string)) {
	userinfo := header.SubscriptionUserInfo
	updateIntervalHeader := header.ProfileUpdateInterval
	if userinfo == "" && updateIntervalHeader == "" {
		return
	}

	status := Status{
		Action:      "SubscriptionInfo",
		Args:        []string{},
		Progress:    -1,
		MaxProgress: -1,
	}

	if userinfo != "" {
		info := provider.NewSubscriptionInfo(userinfo)

		expire := info.Expire
		if expire > 0 && expire < 1_000_000_000_000 {
			expire *= 1000
		}
		status.SubUpload = &info.Upload
		status.SubDownload = &info.Download
		status.SubTotal = &info.Total
		status.SubExpire = &expire
	}

	if interval, ok := parseProfileUpdateInterval(updateIntervalHeader); ok {
		status.SubUpdateInterval = &interval
	}

	bytes, _ := json.Marshal(&status)
	reportStatus(string(bytes))
}

func fetchFromSpare(
	spare string,
	configPath string,
	secure bool,
	cause error,
	budget *budgets.Budget,
	reportStatus func(string),
) (fetchHeader, error) {
	parsed, err := U.Parse(spare)
	if spare == "" || err != nil {
		return fetchHeader{}, cause
	}

	log.Warnln("Subscription address failed (%s), trying the spare address %s from the provider", cause.Error(), parsed.Host)

	if _, ok := budget.Window(time.Now(), budgets.MinAttempt); !ok {
		log.Warnln("Spare address %s skipped: %s", parsed.Host, errFetchBudget.Error())

		return fetchHeader{}, cause
	}

	bytes, _ := json.Marshal(&Status{
		Action:      "FetchConfiguration",
		Args:        []string{parsed.Host},
		Progress:    -1,
		MaxProgress: -1,
	})

	reportStatus(string(bytes))

	header, err := fetchConfig(parsed, configPath, secure, budget, fetchTimeout)
	if errors.Is(err, errDeviceRefused) {
		return header, err
	}

	if err != nil {
		log.Warnln("Spare address %s failed as well: %s", parsed.Host, err.Error())

		return fetchHeader{}, cause
	}

	log.Infoln("Subscription fetched from the spare address %s", parsed.Host)

	return header, nil
}

func FetchAndValid(
	path string,
	url string,
	force bool,
	probe bool,
	secure bool,
	reportStatus func(string),
) error {
	configPath := P.Join(path, "config.yaml")

	total := budgets.Total
	if probe {
		total = budgets.MovePart
	}

	budget := budgets.Within(time.Now(), total)

	info := panel.Read(path)

	previousConfig := configPath + previousSuffix
	refused := false
	replaced := false

	saveLogo := func() string { return info.LogoFile }

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	if _, err := os.Stat(configPath); os.IsNotExist(err) || force {
		url, err := U.Parse(url)
		if err != nil {
			return err
		}

		bytes, _ := json.Marshal(&Status{
			Action:      "FetchConfiguration",
			Args:        []string{url.Host},
			Progress:    -1,
			MaxProgress: -1,
		})

		reportStatus(string(bytes))

		spare := info.SpareAddress(url.String())

		limit := fetchTimeout
		if spare != "" {
			limit = fetchQuickTimeout
		}

		// Прежний конфиг нужен, только если панель откажет устройству: он
		// откладывается переименованием и читается лишь тогда.
		_ = os.Remove(previousConfig)
		_ = os.Rename(configPath, previousConfig)
		defer os.Remove(previousConfig)

		header, err := fetchConfig(url, configPath, secure, budget, limit)
		if err != nil && !errors.Is(err, errDeviceRefused) {
			header, err = fetchFromSpare(spare, configPath, secure, err, budget, reportStatus)
		}

		refused = errors.Is(err, errDeviceRefused) || (err == nil && panel.RefusesDevice(header.Raw))

		if refused && probe {
			return errDeviceRefused
		}

		if errors.Is(err, errDeviceRefused) {
			err = writeRefusedConfig(configPath, previousConfig)
			replaced = true
		}

		if err != nil {
			return err
		}

		reportSubscriptionInfo(header, reportStatus)

		panel.ApplyHeaders(&info, header.Raw, url.String())

		// Срок — до запуска: budget общий с загрузкой провайдеров
		window, _ := budget.Window(time.Now(), logo.Timeout)

		saveLogo = logo.Fetch(ctx, path, info.LogoURL, userAgent(), window)
	}

	defer runtime.GC()

	firstReport := reportStatus
	if refused && !replaced {
		firstReport = func(string) {}
	}

	err := verifyProfile(path, info, saveLogo, budget, firstReport)
	if err != nil && refused && !replaced {
		log.Warnln("The panel refused this device and sent a configuration the core rejects (%s), taking the servers away", err.Error())

		if err := writeRefusedConfig(configPath, previousConfig); err != nil {
			return err
		}

		err = verifyProfile(path, info, saveLogo, budget, reportStatus)
	}

	if err != nil && refused {
		log.Warnln("The configuration without servers was rejected as well (%s), rejecting everything", err.Error())

		if err := writeFile(configPath, strings.NewReader(sentinel.RefusedConfig)); err != nil {
			return err
		}

		err = verifyProfile(path, info, saveLogo, budget, reportStatus)
	}

	return err
}

// panelInfo — panel.json с заголовками этой загрузки: пишется здесь, вместе с
// группами разобранного конфига и логотипом (он качается одновременно с
// провайдерами), до проверки ядром. На ветке отказа устройству проверок до
// трёх — столько же записей; папка загрузки при неудаче выбрасывается целиком.
func verifyProfile(path string, panelInfo panel.Info, saveLogo func() string, budget *budgets.Budget, reportStatus func(string)) error {
	rawCfg, err := unmarshalProfile(path)
	if err != nil {
		return fmt.Errorf("%s: %w", configRejected, err)
	}

	template := rawCfg.Mode

	files := &panel.ProfileFiles{}

	if err := process(rawCfg, parseInput{dir: path, info: panelInfo, files: files}); err != nil {
		return fmt.Errorf("%s: %w", configRejected, err)
	}

	if err := files.Write(path); err != nil {
		return err
	}

	applyGroups(&panelInfo, rawCfg, template)

	report := sentinel.Inspect(rawCfg.Proxy)

	panelInfo.NoServers = report.OnlySentinels && !panelInfo.ShowZeroHosts

	if panelInfo.ShowZeroHosts {
		panelInfo.Sentinels = nil
	} else {
		panelInfo.Sentinels = report.Names
	}

	if len(report.Remarks) > 0 {
		log.Infoln("Subscription sent placeholders instead of servers: %s", strings.Join(report.Remarks, " | "))
	}

	fetchProviders(rawCfg, budget, reportStatus)

	panelInfo.LogoFile = saveLogo()

	if err := panel.Write(path, panelInfo); err != nil {
		return err
	}

	bytes, _ := json.Marshal(&Status{
		Action:      "Verifying",
		Args:        []string{},
		Progress:    0xffff,
		MaxProgress: 0xffff,
	})

	reportStatus(string(bytes))

	cfg, err := Parse(rawCfg)
	if err != nil {
		return fmt.Errorf("%s: %w", configRejected, err)
	}

	err = localproviders.Initial(cfg)

	DestroyProviders(cfg)

	if err != nil {
		return fmt.Errorf("%s: %w", configRejected, err)
	}

	return nil
}

type providerJob struct {
	name   string
	url    *U.URL
	path   string
	bundle string
}

func providerJobs(rawCfg *config.RawConfig) ([]providerJob, int) {
	jobs := []providerJob{}
	paths := map[string]bool{}
	total := 0

	forEachProviders(rawCfg, func(index int, count int, name string, provider map[string]any, prefix string) {
		total = count

		u, uok := provider["url"]
		p, pok := provider["path"]

		if !uok || !pok {
			return
		}

		us, uok := u.(string)
		ps, pok := p.(string)

		if !uok || !pok {
			return
		}

		if _, err := os.Stat(ps); err == nil {
			return
		}

		if paths[ps] {
			return
		}

		paths[ps] = true

		url, err := U.Parse(us)
		if err != nil {
			return
		}

		job := providerJob{name: name, url: url, path: ps}

		if prefix == RULES {
			if pib, ok := provider["path-in-bundle"].(string); ok {
				job.bundle = pib
			}
		}

		jobs = append(jobs, job)
	})

	return jobs, total
}

func reportProvider(reportStatus func(string), action string, args []string, progress int, total int) {
	bytes, _ := json.Marshal(&Status{
		Action:      action,
		Args:        args,
		Progress:    progress,
		MaxProgress: total,
	})

	reportStatus(string(bytes))
}

func fetchProviders(rawCfg *config.RawConfig, budget *budgets.Budget, reportStatus func(string)) {
	jobs, total := providerJobs(rawCfg)

	if len(jobs) == 0 {
		return
	}

	reportProvider(reportStatus, "FetchProviders", []string{jobs[0].name}, total-len(jobs), total)

	budget.EnterProviderPhase()

	var done atomic.Int32

	slots := make(chan struct{}, providerParallel)

	wg := &sync.WaitGroup{}

	for _, job := range jobs {
		wg.Add(1)

		job := job

		safego.Go("fetchProvider", func() {
			defer wg.Done()

			slots <- struct{}{}
			defer func() { <-slots }()

			started := total - len(jobs) + int(done.Add(1))

			reportProvider(reportStatus, "FetchProviders", []string{job.name}, started, total)

			if err := fetchProvider(job, budget); err != nil {
				log.Warnln("Fetch provider %s: %s", job.name, err.Error())

				reportProvider(reportStatus, "ProviderFailed", []string{job.name, err.Error()}, started, total)
			}
		})
	}

	wg.Wait()
}

func fetchProvider(job providerJob, budget *budgets.Budget) error {
	_ = os.MkdirAll(P.Dir(job.path), 0700)

	parts := constant.Path.Resolve(providerPartsDir)

	_ = os.MkdirAll(parts, 0700)

	part, err := os.CreateTemp(parts, P.Base(job.path)+".*.part")
	if err != nil {
		return err
	}

	temp := part.Name()
	_ = part.Close()

	if err := fetchProviderTo(job, temp, budget); err != nil {
		_ = os.Remove(temp)

		return err
	}

	if err := os.Rename(temp, job.path); err != nil {
		_ = os.Remove(temp)

		return err
	}

	return nil
}

func fetchProviderTo(job providerJob, file string, budget *budgets.Budget) error {
	if job.bundle != "" {
		if bundled, err := RB.Open(job.bundle); err == nil {
			defer bundled.Close()

			if err := writeFile(file, bundled); err == nil {
				return nil
			}
		}
	}

	_, err := fetch(job.url, file, false, budget, providerTimeout)

	return err
}

func prefetchProviders(rawCfg *config.RawConfig) {
	fetchProviders(rawCfg, budgets.Within(time.Now(), prefetchBudget), func(string) {})
}

// Недокачанные .part остаются после смерти процесса посреди загрузки. Мост
// поднимается и в процессе интерфейса, пока фоновый может качать, поэтому
// убираются только файлы, в которые давно ничего не писали: живая загрузка
// обновляет .part непрерывно и укладывается в providerTimeout.
func DropProviderParts() {
	parts := constant.Path.Resolve(providerPartsDir)

	entries, err := os.ReadDir(parts)
	if err != nil {
		return
	}

	for _, entry := range entries {
		info, err := entry.Info()
		if err != nil || time.Since(info.ModTime()) < stalePartAge {
			continue
		}

		_ = os.Remove(P.Join(parts, entry.Name()))
	}
}
