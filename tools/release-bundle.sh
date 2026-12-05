#!/usr/bin/env bash
# Builds and verifies the recovery bundle for a release tag, then attaches the
# bundle and its ROOT to a DRAFT GitHub release (created if missing). The draft
# is published by hand, after which immutable releases lock it.
#
# Run by .github/workflows/release-bundle.yml on tag push. Locally:
#   DRY_RUN=1 tools/release-bundle.sh v1.2.3   # build + print notes, no GitHub calls
set -euo pipefail

readonly BUILD_DIR=build
readonly BUNDLE_DIR="$BUILD_DIR/recovery-bundle"
readonly ROOT_FILE="$BUILD_DIR/recovery-bundle-ROOT.txt"
readonly RECOVER_HTML=ShardQuorum-recover.html
readonly NOTES_MARKER='<!-- recovery-bundle-root -->'
readonly DOCS_URL_PATH=blob/main/docs/RECOVERY-BUNDLE.md

fail() {
   echo "release-bundle: $*" >&2
   exit 1
}

build_and_verify() {
   node web/recover/build.js
   # The APK ships the committed HTML in every recovery kit; if it were stale,
   # kits from this release would not match the bundle and its ROOT.
   git diff --quiet -- "$RECOVER_HTML" \
      || fail "committed $RECOVER_HTML is stale for $TAG; run 'node web/recover/build.js', commit, and re-tag"
   node web/recover/test.js
   node web/recover/verify-built.js
   node tools/build-bundle.js
}

# Recomputes the ROOT independently and cross-checks build-bundle.js's output.
read_root() {
   ROOT_HEX=$(sha256sum "$BUNDLE_DIR/MANIFEST.txt" | cut -d' ' -f1)
   grep -qx "$ROOT_HEX" "$ROOT_FILE" \
      || fail "sha256(MANIFEST.txt)=$ROOT_HEX does not match $ROOT_FILE"
   ROOT_WORDS=$(awk 'found { print; exit } /^ROOT \(ByteWords/ { found = 1 }' "$ROOT_FILE")
   [[ -n $ROOT_WORDS ]] || fail "no ByteWords ROOT found in $ROOT_FILE"
}

package() {
   ZIP_PATH="$BUILD_DIR/ShardQuorum-recovery-bundle-$TAG.zip"
   ROOT_ASSET_PATH="$BUILD_DIR/ShardQuorum-recovery-bundle-$TAG-ROOT.txt"
   rm -f "$ZIP_PATH"
   (cd "$BUILD_DIR" && zip -q -r -X "$(basename "$ZIP_PATH")" "$(basename "$BUNDLE_DIR")")
   cp "$ROOT_FILE" "$ROOT_ASSET_PATH"
}

notes_section() {
   cat <<EOF
$NOTES_MARKER
## Recovery bundle ROOT

Store this value with your shards. Years from now it lets you confirm that a copy
of the recovery bundle (\`$(basename "$ZIP_PATH")\`, attached) is authentic.
See [RECOVERY-BUNDLE.md](https://github.com/$GH_REPO/$DOCS_URL_PATH).

- ROOT (hex): \`$ROOT_HEX\`
- ROOT (ByteWords): \`$ROOT_WORDS\`
EOF
}

# Creates or updates the draft release. Refuses to touch a published release,
# which immutable releases would reject anyway.
attach_to_release() {
   local notes_file="$BUILD_DIR/release-notes.md"
   local state
   if ! state=$(gh release view "$TAG" --json isDraft --jq .isDraft 2>/dev/null); then
      notes_section > "$notes_file"
      gh release create "$TAG" --draft --verify-tag --title "$TAG" \
         --notes-file "$notes_file" "$ZIP_PATH" "$ROOT_ASSET_PATH"
      echo "Created draft release $TAG with ROOT $ROOT_HEX"
      return
   fi

   local body
   body=$(gh release view "$TAG" --json body --jq .body)
   if [[ $state != true ]]; then
      if grep -qF "$ROOT_HEX" <<<"$body"; then
         echo "Release $TAG is already published with ROOT $ROOT_HEX; nothing to do"
         return
      fi
      fail "release $TAG was published without this bundle and cannot be amended;" \
         "cut a new tag. Next time, wait for this workflow and publish its draft."
   fi

   gh release upload "$TAG" --clobber "$ZIP_PATH" "$ROOT_ASSET_PATH"
   if grep -qF "$NOTES_MARKER" <<<"$body"; then
      grep -qF "$ROOT_HEX" <<<"$body" \
         || fail "draft $TAG notes carry a different ROOT; delete that section and re-run"
   else
      printf '%s\n\n%s\n' "$body" "$(notes_section)" > "$notes_file"
      gh release edit "$TAG" --notes-file "$notes_file"
   fi
   echo "Updated draft release $TAG with ROOT $ROOT_HEX"
}

main() {
   TAG="${1:?usage: release-bundle.sh <tag>}"
   GH_REPO="${GH_REPO:-OWNER/REPO}"
   cd "$(git rev-parse --show-toplevel)"
   build_and_verify
   read_root
   package
   if [[ ${DRY_RUN:-0} == 1 ]]; then
      echo "--- DRY RUN: would attach $ZIP_PATH and $ROOT_ASSET_PATH with notes:"
      notes_section
      return
   fi
   attach_to_release
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
   main "$@"
fi
