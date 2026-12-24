package main

//#include "bridge.h"
import "C"

import (
	"encoding/json"
	"unsafe"

	"cfa/native/common/safego"
	"cfa/native/config"
	"cfa/native/subtitle"
	"cfa/native/tunnel"
)

//export queryNow
func queryNow(upload, download *C.uint64_t) {
	defer guard("queryNow", func() {})()

	up, down := tunnel.Now()

	*upload = C.uint64_t(up)
	*download = C.uint64_t(down)
}

//export queryTotal
func queryTotal(upload, download *C.uint64_t) {
	defer guard("queryTotal", func() {})()

	up, down := tunnel.Total()

	*upload = C.uint64_t(up)
	*download = C.uint64_t(down)
}

//export queryGroupNames
func queryGroupNames() (result *C.char) {
	defer guard("queryGroupNames", func() {})()

	return marshalJson(tunnel.QueryProxyGroupNames())
}

//export queryGroup
func queryGroup(name C.c_string) (result *C.char) {
	defer guard("queryGroup", func() {})()

	n := C.GoString(name)

	response := tunnel.QueryProxyGroup(n, subtitle.Split)

	if response == nil {
		return nil
	}

	return marshalJson(response)
}

//export healthCheck
func healthCheck(completable unsafe.Pointer, name, node C.c_string) {
	defer guard("healthCheck", func() {})()

	group, member := C.GoString(name), C.GoString(node)

	safego.Go("healthCheck", func() {
		err := func() (err error) {
			defer safego.GuardWith("healthCheck", func(r any) {
				err = panicError("healthCheck", r)
			})()

			return tunnel.HealthCheck(group, member)
		}()

		C.complete(completable, marshalError(err))

		C.release_object(completable)
	})
}

//export healthCheckGroups
func healthCheckGroups(completable unsafe.Pointer, request C.c_string) {
	defer guard("healthCheckGroups", func() {})()

	r := C.GoString(request)

	safego.Go("healthCheckGroups", func() {
		err := func() (err error) {
			defer safego.GuardWith("healthCheckGroups", func(r any) {
				err = panicError("healthCheckGroups", r)
			})()

			var req struct {
				Groups  []string `json:"groups"`
				Exclude []string `json:"exclude"`
				Force   bool     `json:"force"`
			}

			if err := json.Unmarshal([]byte(r), &req); err != nil {
				return err
			}

			return tunnel.HealthCheckGroups(req.Groups, req.Exclude, req.Force)
		}()

		C.complete(completable, marshalError(err))

		C.release_object(completable)
	})
}

//export testProfileDelays
func testProfileDelays(path C.c_string, cellular C.int, node C.c_string) (result *C.char) {
	defer guard("testProfileDelays", func() {})()

	delays, err := tunnel.TestProfileDelays(C.GoString(path), cellular != 0, C.GoString(node))
	if err != nil {
		return nil
	}

	return marshalJson(delays)
}

//export queryProfileDelayProgress
func queryProfileDelayProgress(done, total *C.uint64_t) {
	defer guard("queryProfileDelayProgress", func() {})()

	d, t := tunnel.ProfileDelayProgress()

	*done = C.uint64_t(d)
	*total = C.uint64_t(t)
}

//export queryNodeFingerprints
func queryNodeFingerprints(path C.c_string) (result *C.char) {
	defer guard("queryNodeFingerprints", func() {})()

	return marshalJson(tunnel.NodeFingerprints(C.GoString(path)))
}

//export downloadChecks
func downloadChecks(request C.c_string) (result *C.char) {
	defer guard("downloadChecks", func() {})()

	var req tunnel.DownloadRequest

	if err := json.Unmarshal([]byte(C.GoString(request)), &req); err != nil {
		return marshalJson(map[string]tunnel.DownloadOutcome{})
	}

	return marshalJson(tunnel.DownloadChecks(req))
}

//export notifyNetworkChanged
func notifyNetworkChanged(closeConnections C.int, holdProbes C.int) {
	defer guard("notifyNetworkChanged", func() {})()

	tunnel.OnNetworkChanged(closeConnections != 0, holdProbes != 0)
}

//export probeCurrentNodes
func probeCurrentNodes() {
	defer guard("probeCurrentNodes", func() {})()

	tunnel.ProbeCurrentNodes()
}

//export recoverDeadNodes
func recoverDeadNodes(force C.int) {
	defer guard("recoverDeadNodes", func() {})()

	f := force != 0

	safego.Go("recoverDeadNodes", func() {
		tunnel.RecoverDeadNodes(f)
	})
}

//export setCellular
func setCellular(cellular C.int) (changed C.int) {
	defer guard("setCellular", func() {})()

	if config.SetCellular(cellular != 0) {
		return 1
	}

	return 0
}

//export notifyNetworkReady
func notifyNetworkReady() {
	defer guard("notifyNetworkReady", func() {})()

	tunnel.NoteNetworkReady()
}

//export awaitNetworkSettled
func awaitNetworkSettled() {
	defer guard("awaitNetworkSettled", func() {})()

	tunnel.AwaitNetworkSettled()
}

//export patchSelector
func patchSelector(profile, selector, name C.c_string, restore C.int) (result C.int) {
	defer guard("patchSelector", func() {})()

	p := C.GoString(profile)
	s := C.GoString(selector)
	n := C.GoString(name)

	return C.int(tunnel.PatchSelector(p, s, n, restore != 0))
}

//export queryProviders
func queryProviders() (result *C.char) {
	defer guard("queryProviders", func() {})()

	return marshalJson(tunnel.QueryProviders())
}

//export updateProvider
func updateProvider(completable unsafe.Pointer, pType C.c_string, name C.c_string) {
	defer guard("updateProvider", func() {})()

	t := C.GoString(pType)
	n := C.GoString(name)

	safego.Go("updateProvider", func() {
		err := func() (err error) {
			defer safego.GuardWith("updateProvider", func(r any) {
				err = panicError("updateProvider", r)
			})()

			return tunnel.UpdateProvider(t, n)
		}()

		C.complete(completable, marshalError(err))

		C.release_object(completable)
	})
}
