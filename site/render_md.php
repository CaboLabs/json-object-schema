<?php
/**
 * Renders a Markdown document of the repository as a page.
 *
 * Documents are addressed by their path without the extension: /spec/oojs-spec shows
 * spec/oojs-spec.md, /js/README shows js/README.md. The web server routes those URLs here
 * (see .htaccess); the visitor never sees this script or the file it reads. The Markdown
 * is read from disk and rendered in the browser.
 */

$root = realpath(__DIR__ . '/..');

/** "spec/oojs-spec" for "../spec/oojs-spec.md", "./a//b.md" and similar; null if it is not a safe path. */
function doc_name(string $path): ?string {
    $path = preg_replace('/\.md$/i', '', trim($path));
    $parts = [];
    foreach (explode('/', $path) as $part) {
        if ($part === '' || $part === '.') continue;
        if ($part === '..') {
            if (!$parts) continue;      // a leading ../ means the root: the legacy URLs had it
            array_pop($parts);
            continue;
        }
        if (!preg_match('/^[A-Za-z0-9_][A-Za-z0-9_.\-]*$/', $part)) return null;
        $parts[] = $part;
    }
    return $parts ? implode('/', $parts) : null;
}

/** All the documents that can be shown, as names without extension. */
function all_docs(string $root): array {
    $docs = [];
    $skip = ['site', 'node_modules', 'vendor', 'build', 'dist'];
    $walk = function (string $dir, string $prefix, int $depth) use (&$walk, &$docs, $skip) {
        foreach (scandir($dir) as $entry) {
            if ($entry[0] === '.') continue;
            $full = "$dir/$entry";
            if (is_dir($full)) {
                if ($depth < 4 && !in_array($entry, $skip, true)) $walk($full, "$prefix$entry/", $depth + 1);
            } elseif (preg_match('/\.md$/i', $entry)) {
                $docs[] = $prefix . substr($entry, 0, -3);
            }
        }
    };
    $walk($root, '', 0);
    return $docs;
}

// Old links: /site/render_md.php?md=../spec/oojs-spec.md
if (isset($_GET['md'])) {
    $name = doc_name((string) $_GET['md']);
    if ($name !== null) {
        header('Location: /' . $name, true, 301);
        exit;
    }
}

$name = doc_name((string) ($_GET['doc'] ?? ''));
$file = $name === null ? false : realpath("$root/$name.md");
$found = $file !== false && is_file($file) && strpos($file, $root . DIRECTORY_SEPARATOR) === 0
    && strpos($name, 'site/') !== 0;

if (!$found) {
    http_response_code(404);
    $markdown = "# Not found\n\nThere is no document at this address.";
    $name = null;
} else {
    $markdown = file_get_contents($file);
}
$json = JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE;
?>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>OOJS Documentation</title>
    <script src="https://cdnjs.cloudflare.com/ajax/libs/markdown-it/13.0.2/markdown-it.min.js"></script>
    <script src="https://cdn.jsdelivr.net/npm/mermaid/dist/mermaid.min.js"></script>
    <style>
        body {
            font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Oxygen, Ubuntu, Cantarell, sans-serif;
            max-width: 900px;
            margin: 0 auto;
            padding: 20px;
            background-color: #f5f5f5;
        }
        
        .mermaid {
            display: flex;
            justify-content: center;
            margin: 20px 0;
        }

        .loading {
            color: #666;
            font-style: italic;
        }
        .error {
            background-color: #fee;
            color: #c33;
            padding: 12px;
            border-radius: 4px;
            margin-bottom: 20px;
            border-left: 4px solid #c33;
        }
        .content {
            background: white;
            padding: 1px 30px 30px 30px;
            border-radius: 8px;
            box-shadow: 0 2px 4px rgba(0,0,0,0.1);
        }
        .content h1 { font-size: 28px; margin: 30px 0 15px 0; }
        .content h2 { font-size: 24px; margin: 25px 0 12px 0; }
        .content h3 { font-size: 20px; margin: 20px 0 10px 0; }
        .content p { margin: 12px 0; line-height: 1.7; }
        .content ul, .content ol { margin: 12px 0; padding-left: 30px; }
        .content li { margin: 6px 0; }
        .content table {
            border-collapse: collapse;
            margin: 20px 0;
            width: 100%;
        }
        .content th, .content td {
            border: 1px solid #ddd;
            padding: 10px 12px;
            text-align: left;
        }
        .content th {
            background-color: #f8f8f8;
            font-weight: 600;
        }
        .content code {
            background-color: #f4f4f4;
            padding: 2px 6px;
            border-radius: 3px;
            font-family: 'Monaco', 'Menlo', monospace;
            font-size: 13px;
        }
        .content pre {
            background-color: #f4f4f4;
            padding: 15px;
            border-radius: 4px;
            overflow-x: auto;
        }
        .content pre code {
            background-color: transparent;
            padding: 0;
        }
        .content blockquote {
            border-left: 4px solid #ddd;
            margin: 15px 0;
            padding-left: 15px;
            color: #666;
        }
        img {
            width: 100%;
        }
        /* Narrow screens: tables scroll inside their own box and long words wrap. */
        @media (max-width: 740px) {
            body { padding: 8px; }
            .content { padding: 1px 16px 20px 16px; overflow-wrap: break-word; }
            .content ul, .content ol { padding-left: 22px; }
            .content table { display: block; overflow-x: auto; overflow-wrap: normal; }
            .content :not(pre) > code { overflow-wrap: anywhere; }
            .content table code { overflow-wrap: normal; }
        }
    </style>
</head>
<body>

    <div id="error" class="error" style="display: none;"></div>
    <div id="content" class="content"></div>

    <script>
        // Initialize mermaid
        mermaid.initialize({ startOnLoad: true, theme: 'default' });

        // Create markdown-it instance with mermaid plugin
        const md = window.markdownit({
            html: true,
            linkify: true,
            typographer: true
        });
        // Plugin to handle mermaid code blocks
        md.renderer.rules.fence = function(tokens, idx, options, env, renderer) {
            const token = tokens[idx];
            const info = token.info.trim();
            const content = token.content;

            // Check if this is a mermaid code block
            if (info === 'mermaid') {
                console.log(content);
                
                return `<div class="mermaid">${content}</div>`;
            }

            // Default code block handling
            return `<pre><code class="language-${info}">${md.utils.escapeHtml(content)}</code></pre>`;
        };

        
        // The document and the list of documents, for the links between them
        const DOC_NAME = <?= json_encode($name, $json) ?>;
        const DOC_MARKDOWN = <?= json_encode($markdown, $json) ?>;
        const DOCS = new Set(<?= json_encode($found ? all_docs($root) : [], $json) ?>);

        /** Links to other Markdown files (or folders with a README) become links to their page. */
        function rewriteLinks(contentEl) {
            if (DOC_NAME === null) return;
            const dir = DOC_NAME.split('/').slice(0, -1);
            contentEl.querySelectorAll('a[href]').forEach(a => {
                const href = a.getAttribute('href');
                if (/^([a-z][a-z0-9+.\-]*:|\/\/|#)/i.test(href)) return;
                const m = href.match(/^([^?#]*)([?#].*)?$/);
                const parts = m[1].startsWith('/') ? [] : dir.slice();
                m[1].split('/').forEach(p => {
                    if (p === '' || p === '.') return;
                    if (p === '..') parts.pop(); else parts.push(p);
                });
                const path = parts.join('/');
                const doc = path.replace(/\.md$/i, '');
                if (/\.md$/i.test(path) && DOCS.has(doc)) a.setAttribute('href', '/' + doc + (m[2] || ''));
                else if (!/\.[A-Za-z0-9]+$/.test(path) && DOCS.has(path + '/README')) {
                    a.setAttribute('href', '/' + path + '/README' + (m[2] || ''));
                }
            });
        }

        function loadFile() {
            try {
                const contentEl = document.getElementById('content');
                contentEl.innerHTML = md.render(DOC_MARKDOWN);
                rewriteLinks(contentEl);

                // The page title is the title of the document
                const firstHeading = contentEl.querySelector('h1');
                if (firstHeading) document.title = firstHeading.textContent.trim() + ' — OOJS';

                // Add IDs to headings using GitHub-style slugs so TOC links resolve
                contentEl.querySelectorAll('h1,h2,h3,h4,h5,h6').forEach(h => {
                    if (!h.id) {
                        h.id = h.textContent.trim()
                            .toLowerCase()
                            .replace(/\s+/g, '-')
                            .replace(/[^\w-]/g, '');
                    }
                });

                // Scroll to hash if present in URL
                if (location.hash) {
                    const target = document.getElementById(location.hash.slice(1));
                    if (target) target.scrollIntoView();
                }

                // Render mermaid diagrams
                mermaid.contentLoaded();
            } catch (error) {
                showError(`Error: ${error.message}`);
                document.getElementById('content').innerHTML = '';
            }
        }

        // Load default file on page load
        document.addEventListener('DOMContentLoaded', loadFile);

        // Handle hash link clicks after dynamic content load
        document.addEventListener('click', e => {
            const link = e.target.closest('a[href^="#"]');
            if (!link) return;
            const id = link.getAttribute('href').slice(1);
            const target = document.getElementById(id);
            if (target) {
                e.preventDefault();
                target.scrollIntoView({ behavior: 'smooth', block: 'start' });
                history.pushState(null, '', '#' + id);
            }
        });


        function showError(message) {
            const errorDiv = document.getElementById('error');
            errorDiv.textContent = message;
            errorDiv.style.display = 'block';
        }

        function clearError() {
            document.getElementById('error').style.display = 'none';
        }
    </script>
</body>
</html>