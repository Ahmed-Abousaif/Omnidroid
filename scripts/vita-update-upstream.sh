#!/usr/bin/env sh
# Syncs Omnidroid's Vita3K-Plus fork with nckstwrt/Vita3K-Plus (all-enhancements)
# and moves the modules/vita/upstream/vita3k-plus submodule pin.
#
#   ./scripts/vita-update-upstream.sh              # latest upstream all-enhancements
#   ./scripts/vita-update-upstream.sh --no-push    # pin locally without pushing the fork
#   ./scripts/vita-update-upstream.sh <sha>        # pin a specific fork commit
set -eu

MODULE_DIR=modules/vita/upstream/vita3k-plus
BRANCH=all-enhancements
UPSTREAM_URL=https://github.com/nckstwrt/Vita3K-Plus.git
PUSH=1
TARGET_REF=""
for arg in "$@"; do
    case "$arg" in
        --no-push) PUSH=0 ;;
        *) TARGET_REF=$arg ;;
    esac
done

[ -e "$MODULE_DIR/.git" ] || git submodule update --init -- "$MODULE_DIR"
cd "$MODULE_DIR"
if [ -n "$(git status --porcelain --untracked-files=all)" ]; then
    echo "Vita3K-Plus submodule has local changes. The upstream checkout must stay pristine." >&2
    exit 1
fi
git remote | grep -qx upstream || git remote add upstream "$UPSTREAM_URL"
current=$(git rev-parse HEAD)
git fetch origin "$BRANCH"
git fetch upstream "$BRANCH"

if [ -z "$TARGET_REF" ]; then
    if ! git merge-base --is-ancestor "origin/$BRANCH" "upstream/$BRANCH"; then
        echo "upstream/$BRANCH is not a fast-forward of origin/$BRANCH. Merge it manually in $MODULE_DIR." >&2
        exit 1
    fi
    target=$(git rev-parse "upstream/$BRANCH")
    [ "$PUSH" = 1 ] && git push origin "$target:refs/heads/$BRANCH"
else
    target=$(git rev-parse "$TARGET_REF^{commit}")
fi

git checkout --detach "$target"
if [ "$current" = "$target" ]; then
    echo "Already pinned at $target."
    exit 0
fi
echo "Vita3K-Plus moved from $current to $target"
git log --oneline "$current..$target" | head -30
cd - >/dev/null
git add "$MODULE_DIR"
echo "Staged the new pin. Rebuild with: python3 omnidroid-cores/build_vita3k.py"
