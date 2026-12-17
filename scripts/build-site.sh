#!/usr/bin/env bash
# build-site.sh — Prepare a release of the OOJS website in a single folder to upload.
#
# Usage:
#   ./scripts/build-site.sh [output-dir]      (default: build/website)
#
# The output folder holds `public/`, the document root of the web server:
#
#   public/.htaccess      sends the home page to /site/
#   public/site/          index.html, render_md.php (renders the Markdown files, see .htaccess)
#   public/spec/          the specification and the meta-schema
#   public/docs/          documents, examples/, conformance/
#   public/js/src/        the browser implementation the playground in index.html imports
#   public/<impl>/README.md   one for each implementation (js, js-node, ts, python, php, java, csharp)
#   public/README.md, public/LICENSE
#
# Files are taken from the working tree: everything git tracks or would track (new files
# that are not ignored), so uncommitted edits are published too. The folder is rebuilt
# from scratch each time. At the end, the links of the home page are checked.
#
# Requirements: git, rsync, python3.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${1:-$REPO_ROOT/build/website}"
PUBLIC="$OUT/public"

cd "$REPO_ROOT"

# What the website needs. Add a path here when the site starts to use something else.
PATHSPECS=(
  site
  spec
  docs
  examples
  conformance
  js/src
  README.md
  LICENSE
  ':(glob)*/README.md'
)

rm -rf "$OUT"
mkdir -p "$PUBLIC"

git ls-files --cached --others --exclude-standard -- "${PATHSPECS[@]}" \
  | sort -u > "$OUT/.files"
# A deleted file can still be listed by the index.
while IFS= read -r f; do [[ -e "$f" ]] && echo "$f"; done < "$OUT/.files" > "$OUT/.files.existing"
rsync -a --files-from="$OUT/.files.existing" "$REPO_ROOT/" "$PUBLIC/"
count="$(wc -l < "$OUT/.files.existing")"
rm -f "$OUT/.files" "$OUT/.files.existing"

cp scripts/site/public.htaccess "$PUBLIC/.htaccess"
cp scripts/site/parent.htaccess.sample "$OUT/parent.htaccess.sample"

# ---------------------------------------------------------------------------
# Check that what the home page links to and loads is in the output
# ---------------------------------------------------------------------------
python3 - "$PUBLIC" <<'PY'
import os, re, sys
from urllib.parse import urlsplit

public = sys.argv[1]
site = os.path.join(public, "site")
page = open(os.path.join(site, "index.html"), encoding="utf-8").read()
missing = []

def check(rel, origin):
    target = os.path.normpath(os.path.join(site, rel))
    if not target.startswith(public + os.sep):
        missing.append(f"{origin}: {rel} (outside the document root)")
    elif not os.path.exists(target):
        missing.append(f"{origin}: {rel}")

for m in re.finditer(r'(?:href|src)="([^"]+)"', page):
    url = m.group(1)
    if re.match(r'^(https?:|mailto:|#|data:|javascript:)', url):
        continue
    parts = urlsplit(url)
    if parts.path.startswith("/"):
        # A document with a clean URL: /spec/oojs-spec is public/spec/oojs-spec.md
        target = os.path.join(public, parts.path.lstrip("/"))
        if not os.path.exists(target) and not os.path.exists(target + ".md"):
            missing.append(f"index.html: {parts.path}")
        continue
    check(parts.path, "index.html")
for m in re.finditer(r"from\s+'(\.[^']+)'", page):
    check(m.group(1), "index.html (import)")

# Relative imports inside the modules the page imports.
for root, _, files in os.walk(os.path.join(public, "js", "src")):
    for name in files:
        if name.endswith(".js"):
            text = open(os.path.join(root, name), encoding="utf-8").read()
            for m in re.finditer(r"from\s+['\"](\.[^'\"]+)['\"]", text):
                target = os.path.normpath(os.path.join(root, m.group(1)))
                if not os.path.exists(target):
                    missing.append(f"js/src/{name}: {m.group(1)}")

if missing:
    print("The website links to files that are not in the output:", file=sys.stderr)
    for item in missing:
        print("  " + item, file=sys.stderr)
    sys.exit(1)
PY

echo "Website built in $OUT"
echo "  $count files in public/"
echo "  Upload the contents of public/ to the document root of the server."
echo "  (parent.htaccess.sample is only for a host whose document root is the parent of public/.)"
