// Package buildinfo holds the version the binary was built with.
//
// The values are set at build time:
//
//	go build -ldflags "-X github.com/vetalguru/moneylog/server/internal/buildinfo.Version=0.1.0 \
//	    -X github.com/vetalguru/moneylog/server/internal/buildinfo.Commit=abc1234"
package buildinfo

// Version is the release version (SemVer) or "dev" for local builds.
var Version = "dev"

// Commit is the git commit the binary was built from.
var Commit = "unknown"

// APIVersion is the major version of the REST API served under /api/v1.
const APIVersion = "v1"

// Info is what GET /api/version returns.
type Info struct {
	Version    string `json:"version"`
	Commit     string `json:"commit"`
	APIVersion string `json:"api"`
}

// Current returns the build information of this binary.
func Current() Info {
	return Info{Version: Version, Commit: Commit, APIVersion: APIVersion}
}
