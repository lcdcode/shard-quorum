#!/usr/bin/env bash
# Tests tools/release-bundle.sh's release handling against a stubbed `gh`.
# Run: tools/test-release-bundle.sh
set -uo pipefail
# shellcheck source-path=SCRIPTDIR

SCRIPT="$(cd "$(dirname "$0")" && pwd)/release-bundle.sh"
readonly SCRIPT
readonly HEX_A=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
readonly HEX_B=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
passed=0
failed=0

check() {
   local name=$1
   shift
   if "$@"; then
      passed=$((passed + 1))
   else
      failed=$((failed + 1))
      echo "FAIL: $name" >&2
   fi
}

# Fresh sandbox: a stub `gh` on PATH whose release state lives in $STUB_DIR.
setup() {
   SANDBOX=$(mktemp -d)
   export STUB_DIR="$SANDBOX/stub"
   mkdir -p "$STUB_DIR/bin" "$SANDBOX/build"
   : > "$STUB_DIR/calls.log"
   cat > "$STUB_DIR/bin/gh" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$STUB_DIR/calls.log"
case "$1 $2" in
   "release view")
      [[ -f $STUB_DIR/exists ]] || exit 1
      if [[ $* == *isDraft* ]]; then cat "$STUB_DIR/isDraft"; else cat "$STUB_DIR/body"; fi ;;
   "release edit")
      while [[ $# -gt 0 ]]; do
         [[ $1 == --notes-file ]] && cp "$2" "$STUB_DIR/body"
         shift
      done ;;
esac
EOF
   chmod +x "$STUB_DIR/bin/gh"
   export PATH="$STUB_DIR/bin:$PATH"
}

given_release() {
   local is_draft=$1 body=$2
   touch "$STUB_DIR/exists"
   echo "$is_draft" > "$STUB_DIR/isDraft"
   printf '%s' "$body" > "$STUB_DIR/body"
}

# Runs attach_to_release in a subshell (fail() exits) with ROOT = $1.
attach() {
   (
      cd "$SANDBOX" || exit 1
      # shellcheck source=release-bundle.sh
      source "$SCRIPT"
      # Globals consumed by attach_to_release; the subshell scoping is intended.
      # shellcheck disable=SC2034,SC2030
      TAG=v9.9.9 GH_REPO=owner/repo ROOT_HEX=$1 ROOT_WORDS="able acid"
      # shellcheck disable=SC2034
      ZIP_PATH=build/bundle.zip ROOT_ASSET_PATH=build/root.txt
      attach_to_release
   ) > "$SANDBOX/out.log" 2>&1
}

called() { grep -q "$1" "$STUB_DIR/calls.log"; }
not_called() { ! called "$1"; }
body_has() { grep -qF "$1" "$STUB_DIR/body"; }

setup
attach "$HEX_A"
check "no release: exits 0" test $? -eq 0
check "no release: creates a draft" called "release create v9.9.9 --draft --verify-tag"
check "no release: notes carry ROOT" grep -q "$HEX_A" "$SANDBOX/build/release-notes.md"

setup
given_release true "My notes"
attach "$HEX_A"
check "draft without ROOT: exits 0" test $? -eq 0
check "draft without ROOT: uploads assets" called "release upload v9.9.9 --clobber"
check "draft without ROOT: keeps user notes" body_has "My notes"
check "draft without ROOT: appends ROOT" body_has "$HEX_A"

setup
given_release true "<!-- recovery-bundle-root --> $HEX_A"
attach "$HEX_A"
check "draft with same ROOT: exits 0" test $? -eq 0
check "draft with same ROOT: re-uploads" called "release upload"
check "draft with same ROOT: leaves notes alone" not_called "release edit"

setup
given_release true "<!-- recovery-bundle-root --> $HEX_B"
attach "$HEX_A"
check "draft with other ROOT: fails" test $? -ne 0
check "draft with other ROOT: explains" grep -q "different ROOT" "$SANDBOX/out.log"

setup
given_release false "<!-- recovery-bundle-root --> $HEX_A"
attach "$HEX_A"
check "published with ROOT: exits 0" test $? -eq 0
check "published with ROOT: uploads nothing" not_called "release upload"

setup
given_release false "Published without a bundle"
attach "$HEX_A"
check "published without ROOT: fails" test $? -ne 0
check "published without ROOT: uploads nothing" not_called "release upload"
check "published without ROOT: says to re-tag" grep -q "cut a new tag" "$SANDBOX/out.log"

# read_root cross-checks the ROOT file against sha256(MANIFEST.txt).
setup
mkdir -p "$SANDBOX/build/recovery-bundle"
echo "abc  README.txt" > "$SANDBOX/build/recovery-bundle/MANIFEST.txt"
manifest_hex=$(sha256sum "$SANDBOX/build/recovery-bundle/MANIFEST.txt" | cut -d' ' -f1)
read_root_with() {
   printf 'ROOT (hex):\n%s\n\nROOT (ByteWords, x):\nable acid\n' "$1" \
      > "$SANDBOX/build/recovery-bundle-ROOT.txt"
   # shellcheck source=release-bundle.sh disable=SC2031
   (cd "$SANDBOX" && source "$SCRIPT" && read_root && echo "$ROOT_WORDS") > "$SANDBOX/out.log" 2>&1
}
read_root_with "$manifest_hex"
check "read_root: accepts a matching ROOT" test $? -eq 0
check "read_root: extracts ByteWords" grep -qx "able acid" "$SANDBOX/out.log"
read_root_with "$HEX_B"
check "read_root: rejects a mismatched ROOT" test $? -ne 0

echo "$passed checks passed, $failed failed."
[[ $failed -eq 0 ]]
