#!/bin/bash
# Puts pictures on a branch of their own: one commit with no history.
#   publish-pictures.sh <folder> <branch>
# From main the branch is as named, from anywhere else with "-next" added.
set -euo pipefail
target=$2
[ "$GITHUB_REF" = refs/heads/main ] || target="$target-next"
cd "$1"
rm -rf .git
git init -q -b "$target"
git add ./*.png
git -c user.name=ci -c user.email=ci@users.noreply.github.com commit -qm "Screens of ${GITHUB_SHA::7}"
git push -qf "https://x-access-token:$TOKEN@github.com/$GITHUB_REPOSITORY" "$target"
