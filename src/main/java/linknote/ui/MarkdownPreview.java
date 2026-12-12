package linknote.ui;

import com.vladsch.flexmark.ast.HtmlInline;
import com.vladsch.flexmark.ast.Image;
import com.vladsch.flexmark.ast.ImageRef;
import com.vladsch.flexmark.ast.Text;
import com.vladsch.flexmark.ext.tables.TableCell;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.ext.wikilink.WikiImage;
import com.vladsch.flexmark.ext.wikilink.WikiLink;
import com.vladsch.flexmark.ext.wikilink.WikiLinkExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.html.HtmlWriter;
import com.vladsch.flexmark.html.renderer.NodeRenderer;
import com.vladsch.flexmark.html.renderer.NodeRendererContext;
import com.vladsch.flexmark.html.renderer.NodeRenderingHandler;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Block;
import com.vladsch.flexmark.util.ast.Document;
import com.vladsch.flexmark.util.data.MutableDataSet;


import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class MarkdownPreview {
    private static final Pattern HTML_TAG = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9-]*)(?=\\s|/?>)");
    private static final Set<String> VOID_TAGS = Set.of("area", "base", "br", "col", "embed", "hr", "img", "input",
            "link", "meta", "param", "source", "track", "wbr");
    private final Parser parser;
    private final HtmlRenderer renderer;

    public MarkdownPreview() {
        var options = new MutableDataSet()
                .set(Parser.EXTENSIONS, List.of(WikiLinkExtension.create(), TablesExtension.create()))
                .set(WikiLinkExtension.IMAGE_LINKS, true)
                .set(HtmlRenderer.ESCAPE_HTML, true)
                .set(HtmlRenderer.DO_NOT_RENDER_LINKS, true);
        parser = Parser.builder(options).customInlineParserExtensionFactory(new MathSyntax.Factory()).build();
        renderer = HtmlRenderer.builder(options).nodeRendererFactory(ignored -> new LocalRenderer()).build();
    }

    public List<String> wikiTargets(String markdown) {
        return wikiSpans(markdown).stream().map(WikiSpan::target).distinct().toList();
    }

    public record WikiSpan(int start, int end, String target) { }

    public List<WikiSpan> wikiSpans(String markdown) {
        var spans = new java.util.ArrayList<WikiSpan>();
        for (var node : parse(markdown).getDescendants()) {
            if (node instanceof WikiLink link && !wikiTarget(link).isEmpty())
                spans.add(new WikiSpan(link.getStartOffset(), link.getEndOffset(), wikiTarget(link)));
        }
        return List.copyOf(spans);
    }

    /** Replace only AST links resolved to the target in the original catalog. */
    public String rewrite(String body, linknote.links.NoteCatalog catalog, java.util.UUID target, String replacement) {
        var result = new StringBuilder(body);
        var spans = wikiSpans(body);
        for (int i = spans.size() - 1; i >= 0; i--) {
            var span = spans.get(i);
            var resolved = catalog.resolve(span.target());
            if (resolved.match() == linknote.links.NoteCatalog.Match.FOUND && resolved.note().id().equals(target))
                result.replace(span.start(), span.end(), "[[" + replacement + "]]");
        }
        return result.toString();
    }

    public record FormulaSpan(int start, int end, boolean display) { }
    public java.util.Optional<FormulaSpan> formulaAt(String body, int caret) {
        for (var node : parse(body).getDescendants()) if (node instanceof MathSyntax.Formula formula
                && caret >= formula.source.getStartOffset() && caret <= formula.source.getEndOffset())
            return java.util.Optional.of(new FormulaSpan(formula.source.getStartOffset(), formula.source.getEndOffset(), formula.display));
        return java.util.Optional.empty();
    }

    public record ImageSpan(int start, int end, String url) { }
    public List<ImageSpan> imageSpans(String markdown) {
        var result = new ArrayList<ImageSpan>();
        for (var node : parse(markdown).getDescendants()) {
            if (node instanceof Image image)
                result.add(new ImageSpan(image.getUrl().getStartOffset(), image.getUrl().getEndOffset(), image.getUrl().toString()));
            if (node instanceof ImageRef) throw new IllegalArgumentException("分享图片请使用内联语法 ![说明](相对路径)，引用式图片尚不支持");
        }
        return List.copyOf(result);
    }
    private java.util.function.Function<String, String> imageResolver;
    public String render(String markdown, java.util.function.Function<String, String> resolver) {
        imageResolver = resolver;
        try { return render(markdown); } finally { imageResolver = null; }
    }

    public String render(String markdown) {
        String body = renderer.render(parse(markdown));
        boolean hasMath = body.contains("class=\"math-inline\"") || body.contains("class=\"math-display\"");
        String policy = hasMath ? KaTeXAssets.policy() + "; img-src data:" : "default-src 'none'; style-src 'unsafe-inline'; img-src data:";
        return """
                <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
                <meta http-equiv="Content-Security-Policy" content="%s">
                %s
                <style>
                body{font:16px/1.7 'Segoe UI','Microsoft YaHei UI',sans-serif;color:#24352e;
                     background:#fff;margin:0;padding:14px 22px;overflow-wrap:break-word}
                h1,h2,h3{color:#20352b;line-height:1.35;font-weight:650}
                h1{font-size:27px;margin:0 0 .45em} h2{font-size:21px;margin-top:1.2em}
                h3{font-size:17px} p{margin:0 0 .8em}
                code{background:#eff3ee;padding:.13em .3em;border-radius:3px}
                pre{background:#f3f5f1;padding:12px;overflow:auto;border-radius:6px}
                pre code{background:transparent;padding:0}
                blockquote{margin-left:0;padding-left:12px;border-left:3px solid #a1c2b0;color:#456357}
                a[data-linknote-target]{color:#166044;font-weight:600;text-decoration:underline}
                table{border-collapse:collapse;max-width:100%%;margin:1em 0;color:inherit}
                td,th{border:1px solid #dce5dd;padding:5px 10px}
                th{background:#edf4ef;text-align:left} tr:nth-child(even){background:#f7f9f6}
                .math-display{display:block;overflow-x:auto;padding:2px 0;text-align:center}
                .math-error{color:#9d4028}
                .katex-display{margin:.45em 0}
                </style></head><body>
                %s%s</body></html>
                """.formatted(policy, hasMath ? KaTeXAssets.style() : "", body, hasMath ? KaTeXAssets.script() : "");
    }

    private Document parse(String markdown) {
        Document document = parser.parse(markdown);
        if (markdown.indexOf('<') < 0) {
            return document;
        }
        var openTags = new ArrayDeque<String>();
        var literalLinks = new ArrayList<WikiLink>();
        // Inline tags and the text they enclose are separate nodes in the Markdown tree.
        for (var node : document.getDescendants()) {
            if (node instanceof Block || node instanceof TableCell) {
                openTags.clear();
            } else if (node instanceof HtmlInline html) {
                updateHtmlScope(openTags, html.getChars().toString());
            } else if (!openTags.isEmpty() && node instanceof WikiLink link) {
                literalLinks.add(link);
            }
        }
        for (WikiLink link : literalLinks) {
            link.insertBefore(new Text(link.getChars()));
            link.unlink();
        }
        return document;
    }

    private static void updateHtmlScope(ArrayDeque<String> openTags, String source) {
        var matcher = HTML_TAG.matcher(source);
        if (!matcher.lookingAt()) {
            return;
        }
        String name = matcher.group(2).toLowerCase(Locale.ROOT);
        if (!matcher.group(1).isEmpty()) {
            if (name.equals(openTags.peek())) {
                openTags.pop();
            }
        } else if (!source.endsWith("/>") && !VOID_TAGS.contains(name)) {
            openTags.push(name);
        }
    }

    private static String wikiTarget(WikiLink link) {
        String source = link.getChars().toString();
        String target = source.substring(2, source.length() - 2).strip();
        if (target.isEmpty() || target.indexOf('|') >= 0 || target.indexOf('#') >= 0
                || target.indexOf('[') >= 0 || target.indexOf(']') >= 0
                || target.indexOf('\\') >= 0 || target.codePoints().anyMatch(Character::isISOControl)) {
            return "";
        }
        return target;
    }

    private final class LocalRenderer implements NodeRenderer {
        @Override
        public Set<NodeRenderingHandler<?>> getNodeRenderingHandlers() {
            return Set.of(
                    new NodeRenderingHandler<>(WikiLink.class, this::wikiLink),
                    new NodeRenderingHandler<>(MathSyntax.Formula.class, this::formula),
                    new NodeRenderingHandler<>(WikiImage.class, (node, context, html) -> html.text(node.getChars())),
                    new NodeRenderingHandler<>(Image.class, this::image),
                    new NodeRenderingHandler<>(ImageRef.class, (node, context, html) -> html.text(node.getText())));
        }

        private void wikiLink(WikiLink link, NodeRendererContext context, HtmlWriter html) {
            String target = wikiTarget(link);
            if (target.isEmpty()) {
                html.text(link.getChars());
                return;
            }
            html.attr("href", "#").attr("data-linknote-target", target)
                    .withAttr().tag("a").text(target).tag("/a");
        }

        private void image(Image node, NodeRendererContext context, HtmlWriter html) {
            if (imageResolver == null) { html.text(node.getText()); return; }
            try {
                String source = imageResolver.apply(node.getUrl().toString());
                html.attr("src", source).attr("alt", node.getText()).attr("style", "max-width:100%;height:auto").withAttr().tagVoid("img");
            } catch (RuntimeException error) { html.text("[图片不可用：" + error.getMessage() + "]"); }
        }

        private void formula(MathSyntax.Formula formula, NodeRendererContext context, HtmlWriter html) {
            html.attr("class", formula.display ? "math-display" : "math-inline")
                    .withAttr().tag("span").text(formula.source).tag("/span");
        }
    }
}
