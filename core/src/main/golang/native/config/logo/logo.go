// Package logo — логотип провайдера в папке подписки.
package logo

import (
	"context"
	"io"
	"net/http"
	"os"
	P "path"
	"strings"
	"sync"
	"time"

	"cfa/native/common"
	"cfa/native/common/safego"

	clashHttp "github.com/metacubex/mihomo/component/http"
)

// Timeout — предел загрузки логотипа
const Timeout = 10 * time.Second

const (
	maxBytes = 2 << 20
	baseName = "logo"
)

var extensions = map[string]string{
	"image/png":                ".png",
	"image/jpeg":               ".jpg",
	"image/webp":               ".webp",
	"image/avif":               ".avif",
	"image/gif":                ".gif",
	"image/svg+xml":            ".svg",
	"image/bmp":                ".bmp",
	"image/x-icon":             ".ico",
	"image/vnd.microsoft.icon": ".ico",
}

type image struct {
	body      []byte
	extension string
}

// Fetch начинает загрузку и сразу возвращается: остальная подписка её не ждёт.
// Полученная функция дожидается конца, кладёт логотип в папку dir и отдаёт имя
// файла; повторный вызов — тот же ответ. Без неё папка не тронута.
//
// Сбой загрузки оставляет прежний логотип: иначе он пропадал бы до следующего
// удачного обновления. Убирается логотип, только когда панель перестала его слать.
func Fetch(ctx context.Context, dir, url, userAgent string, limit time.Duration) (save func() string) {
	if url == "" {
		return sync.OnceValue(func() string {
			remove(dir)

			return ""
		})
	}

	loaded := make(chan *image, 1)

	safego.Go("fetchLogo", func() {
		defer close(loaded)

		if limit > 0 {
			loaded <- load(ctx, url, userAgent, limit)
		}
	})

	return sync.OnceValue(func() string {
		fresh := <-loaded
		if fresh == nil {
			return kept(dir)
		}

		remove(dir)

		name := baseName + fresh.extension
		if err := common.WriteFile(P.Join(dir, name), fresh.body, false); err != nil {
			return ""
		}

		return name
	})
}

func load(ctx context.Context, url, userAgent string, limit time.Duration) *image {
	ctx, cancel := context.WithTimeout(ctx, limit)
	defer cancel()

	response, err := clashHttp.HttpRequest(ctx, url, http.MethodGet, http.Header{
		"User-Agent": {userAgent},
		"Accept":     {"image/*"},
	}, nil)
	if err != nil {
		return nil
	}

	defer response.Body.Close()

	if response.StatusCode/100 != 2 {
		return nil
	}

	extension, ok := extensions[strings.TrimSpace(strings.Split(response.Header.Get("Content-Type"), ";")[0])]
	if !ok {
		return nil
	}

	body, err := io.ReadAll(io.LimitReader(response.Body, maxBytes+1))
	if err != nil || len(body) > maxBytes || len(body) == 0 {
		return nil
	}

	return &image{body: body, extension: extension}
}

func kept(dir string) string {
	for _, extension := range extensions {
		if _, err := os.Stat(P.Join(dir, baseName+extension)); err == nil {
			return baseName + extension
		}
	}

	return ""
}

func remove(dir string) {
	for _, extension := range extensions {
		_ = os.Remove(P.Join(dir, baseName+extension))
	}
}
