# scripts/vita-update-upstream.ps1
# Syncs Omnidroid's Vita3K-Plus fork with nckstwrt/Vita3K-Plus (all-enhancements)
# and moves the modules/vita/upstream/vita3k-plus submodule pin.
#
#   .\scripts\vita-update-upstream.ps1             # latest upstream all-enhancements
#   .\scripts\vita-update-upstream.ps1 -NoPush     # pin locally without pushing the fork
#   .\scripts\vita-update-upstream.ps1 -TargetRef <sha>  # pin a specific fork commit

param (
    [string]$TargetRef = "",
    [switch]$NoPush
)

$ErrorActionPreference = "Stop"
$ModuleDir = "modules/vita/upstream/vita3k-plus"
$Branch = "all-enhancements"
$UpstreamUrl = "https://github.com/nckstwrt/Vita3K-Plus.git"

if (-not (Test-Path "$ModuleDir/.git")) {
    git submodule update --init -- $ModuleDir
}

Push-Location $ModuleDir
try {
    if (git status --porcelain --untracked-files=all) {
        throw "Vita3K-Plus submodule has local changes. The upstream checkout must stay pristine."
    }
    if (-not (git remote | Select-String -SimpleMatch -Pattern "upstream" -Quiet)) {
        git remote add upstream $UpstreamUrl
    }
    $current = (git rev-parse HEAD).Trim()

    git fetch origin $Branch
    git fetch upstream $Branch

    if ([string]::IsNullOrWhiteSpace($TargetRef)) {
        # Fast-forward the fork's branch to upstream. A non-fast-forward means the fork
        # carries its own commits or upstream rewrote history: stop and merge by hand.
        git merge-base --is-ancestor origin/$Branch upstream/$Branch
        if ($LASTEXITCODE -ne 0) {
            throw "upstream/$Branch is not a fast-forward of origin/$Branch. Merge it manually in $ModuleDir."
        }
        $target = (git rev-parse "upstream/$Branch").Trim()
        if (-not $NoPush) {
            git push origin "${target}:refs/heads/$Branch"
        }
    } else {
        $target = (git rev-parse "$TargetRef^{commit}").Trim()
    }

    git checkout --detach $target
    if ($current -eq $target) {
        Write-Host "Already pinned at $target." -ForegroundColor Green
        return
    }
    Write-Host "Vita3K-Plus moved from $current to $target" -ForegroundColor Cyan
    git log --oneline "$current..$target" | Select-Object -First 30
} finally {
    Pop-Location
}

git add $ModuleDir
Write-Host "Staged the new pin. Rebuild with: python omnidroid-cores/build_vita3k.py" -ForegroundColor Cyan
