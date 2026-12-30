package co.vimagox.huella.site;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.node.Heading;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Writes Huella's web site, to be served at vimagox.dev/huella/ (or anywhere: every link is relative):
 *
 * <ul>
 *     <li>{@code index.html}: {@code site/index.html} in the page template.</li>
 *     <li>{@code docs/<name>.html}: each Markdown file {@code site/docs.txt} lists, from {@code docs/}, in the order
 *     it lists them, with the docs' navigation beside it. A link to another doc goes to its page; a link to any other
 *     file of the repository goes to GitHub.</li>
 *     <li>{@code assets/}: the brand's files, the fonts and {@code site.css}.</li>
 * </ul>
 */
public final class SiteBuilder {
    static final String URL = "https://vimagox.dev/huella/";
    static final String REPO = "https://github.com/vimagox/huella";
    static final String NAME = "Huella";
    static final String DESCRIPTION = "Huella records what a person does in a JavaFX app as steps anyone can read, "
            + "and plays them back: to reproduce a bug, turn a session into a test, or run one scenario over many "
            + "cases.";

    private final Path site, docs, brand, out;
    private final Parser parser;
    private final HtmlRenderer renderer;

    SiteBuilder(Path site, Path docs, Path brand, Path out) {
        this.site = site;
        this.docs = docs;
        this.brand = brand;
        this.out = out;
        List<Extension> extensions = Arrays.asList(TablesExtension.create(), HeadingAnchorExtension.create());
        parser = Parser.builder().extensions(extensions).build();
        renderer = HtmlRenderer.builder().extensions(extensions).build();
    }

    public static void main(String[] argv) throws IOException {
        Map<String, String> a = new LinkedHashMap<>();
        for (int i = 0; i + 1 < argv.length; i += 2) a.put(argv[i].replaceFirst("^--", ""), argv[i + 1]);
        for (String k : Arrays.asList("site", "docs", "brand", "out")) {
            if (!a.containsKey(k)) throw new IllegalArgumentException("SiteBuilder needs --" + k);
        }
        Path out = Paths.get(a.get("out"));
        new SiteBuilder(Paths.get(a.get("site")), Paths.get(a.get("docs")), Paths.get(a.get("brand")), out).build();
        System.out.println("Wrote " + out.toAbsolutePath().resolve("index.html"));
    }

    /** A doc: its file, its page's name, its title (its first heading) and the section of the navigation it is in. */
    static final class Doc {
        final String file, page, section;
        String title;

        Doc(String file, String section) {
            this.file = file;
            this.page = file.replaceFirst("\\.md$", ".html");
            this.section = section;
        }
    }

    void build() throws IOException {
        delete(out);
        Files.createDirectories(out.resolve("assets/fonts"));
        copy(site.resolve("site.css"), out.resolve("assets/site.css"));
        try (Stream<Path> fonts = Files.list(site.resolve("assets/fonts"))) {
            for (Path f : fonts.collect(Collectors.toList())) {
                copy(f, out.resolve("assets/fonts").resolve(f.getFileName().toString()));
            }
        }
        try (Stream<Path> files = Files.list(brand)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".svg")).collect(Collectors.toList())) {
                copy(f, out.resolve("assets").resolve(f.getFileName().toString()));
            }
        }
        // the docs' pictures, where their pages find them
        try (Stream<Path> files = Files.list(docs)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".png")).collect(Collectors.toList())) {
                copy(f, out.resolve("docs").resolve(f.getFileName().toString()));
            }
        }

        List<Doc> list = docs();
        String template = read(site.resolve("template.html"));
        String landing = read(site.resolve("index.html"));
        write(out.resolve("index.html"),
                page(template, "", NAME + " · The replay button for JavaFX apps", DESCRIPTION, "home", landing, ""));

        for (int i = 0; i < list.size(); i++) {
            Doc d = list.get(i);
            Node document = parser.parse(read(docs.resolve(d.file)));
            String html = links(renderer.render(document), list);
            StringBuilder body = new StringBuilder("<div class=\"docs\">\n")
                    .append("<nav class=\"docs-nav\" aria-label=\"Docs\">\n")
                    .append(nav(list, d)).append("</nav>\n<article class=\"doc\">\n").append(html);
            body.append("<nav class=\"pager\" aria-label=\"Next and previous\">");
            if (i > 0) {
                body.append("<a class=\"prev\" href=\"").append(list.get(i - 1).page)
                        .append("\"><span>Previous</span>").append(h(list.get(i - 1).title)).append("</a>");
            }
            if (i + 1 < list.size()) {
                body.append("<a class=\"next\" href=\"").append(list.get(i + 1).page)
                        .append("\"><span>Next</span>").append(h(list.get(i + 1).title)).append("</a>");
            }
            body.append("</nav>\n<p class=\"edit\"><a href=\"").append(REPO).append("/blob/main/docs/").append(d.file)
                    .append("\">Edit this page on GitHub</a></p>\n</article>\n");
            String toc = toc(document);
            body.append("<aside class=\"toc\">")
                    .append(toc.isEmpty() ? "" : "<p>On this page</p>\n<ul>\n" + toc + "</ul>")
                    .append("</aside>\n</div>\n");
            write(out.resolve("docs").resolve(d.page),
                    page(template, "../", d.title + " · " + NAME, summary(document), "docs", body.toString(),
                            "docs/" + d.page));
        }
        // docs/ itself goes to the first doc
        write(out.resolve("docs/index.html"), redirect(list.get(0).page));
    }

    /** {@code site/docs.txt}: a doc on each line ({@code scripts.md}); a section's name on a line before its docs. */
    List<Doc> docs() throws IOException {
        List<Doc> list = new ArrayList<>();
        String section = "";
        for (String line : Files.readAllLines(site.resolve("docs.txt"), StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (!line.endsWith(".md")) {
                section = line;
                continue;
            }
            if (!Files.exists(docs.resolve(line))) {
                throw new IOException("docs.txt lists " + line + ", which is not in " + docs);
            }
            Doc d = new Doc(line, section);
            d.title = firstHeading(parser.parse(read(docs.resolve(line))), line);
            list.add(d);
        }
        if (list.isEmpty()) throw new IOException("docs.txt lists no docs");
        return list;
    }

    private static String nav(List<Doc> list, Doc current) {
        StringBuilder b = new StringBuilder();
        String section = null;
        for (Doc d : list) {
            if (!d.section.equals(section)) {
                if (section != null) b.append("</ul>\n");
                if (!d.section.isEmpty()) b.append("<p>").append(h(d.section)).append("</p>\n");
                b.append("<ul>\n");
                section = d.section;
            }
            b.append("<li><a href=\"").append(d.page).append("\"")
                    .append(d == current ? " aria-current=\"page\"" : "").append(">")
                    .append(h(d.title)).append("</a></li>\n");
        }
        return b.append("</ul>\n").toString();
    }

    private static final Pattern HREF = Pattern.compile("(href|src)=\"([^\"]*)\"");

    /** Links between docs go to their pages; links to the repository's other files, to GitHub. */
    static String links(String html, List<Doc> list) {
        Matcher m = HREF.matcher(html);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String attr = m.group(1), url = m.group(2), to = url;
            if (!url.isEmpty() && !url.startsWith("#") && !url.matches("^[a-z]+:.*") && !url.startsWith("/")) {
                String path = url, anchor = "";
                int hash = url.indexOf('#');
                if (hash >= 0) {
                    path = url.substring(0, hash);
                    anchor = url.substring(hash);
                }
                Doc doc = null;
                for (Doc d : list) if (d.file.equals(path)) doc = d;
                if (doc != null) {
                    to = doc.page + anchor;
                } else if (path.endsWith(".png") && !path.contains("/")) {
                    to = url; // a picture of the docs': copied beside the pages
                } else {
                    // the repository's file, relative to docs/
                    String repoPath = Paths.get("docs").resolve(path).normalize().toString().replace('\\', '/');
                    to = REPO + (path.endsWith("/") || !path.contains(".") ? "/tree/main/" : "/blob/main/") + repoPath
                            + anchor;
                }
            }
            m.appendReplacement(b, Matcher.quoteReplacement(attr + "=\"" + to + "\""));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** The doc's second-level headings, as links. */
    private String toc(Node document) {
        StringBuilder b = new StringBuilder();
        for (Node n = document.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof Heading && ((Heading) n).getLevel() == 2) {
                String html = renderer.render(n);
                Matcher id = Pattern.compile("id=\"([^\"]+)\"").matcher(html);
                if (id.find()) {
                    b.append("<li><a href=\"#").append(id.group(1)).append("\">").append(h(text(n)))
                            .append("</a></li>\n");
                }
            }
        }
        return b.toString();
    }

    private static String firstHeading(Node document, String fallback) {
        for (Node n = document.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof Heading && ((Heading) n).getLevel() == 1) return text(n);
        }
        return fallback;
    }

    /** The doc's first paragraph, as its description. */
    private String summary(Node document) {
        for (Node n = document.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof org.commonmark.node.Paragraph) {
                String t = text(n).replaceAll("\\s+", " ").trim();
                return t.length() > 200 ? t.substring(0, t.lastIndexOf(' ', 197)) + "…" : t;
            }
        }
        return DESCRIPTION;
    }

    private static String text(Node n) {
        StringBuilder b = new StringBuilder();
        collect(n, b);
        return b.toString();
    }

    private static void collect(Node n, StringBuilder b) {
        if (n instanceof Text) b.append(((Text) n).getLiteral());
        else if (n instanceof org.commonmark.node.Code) b.append(((org.commonmark.node.Code) n).getLiteral());
        else if (n instanceof org.commonmark.node.SoftLineBreak) b.append(' ');
        for (Node c = n.getFirstChild(); c != null; c = c.getNext()) collect(c, b);
    }

    static String page(String template, String root, String title, String description, String current, String content,
                       String path) {
        return template
                .replace("{{root}}", root)
                .replace("{{title}}", h(title))
                .replace("{{description}}", h(description))
                .replace("{{url}}", URL + path)
                .replace("{{home-current}}", current.equals("home") ? " aria-current=\"page\"" : "")
                .replace("{{docs-current}}", current.equals("docs") ? " aria-current=\"page\"" : "")
                .replace("{{content}}", content.replace("{{root}}", root));
    }

    private static String redirect(String to) {
        return "<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><title>Huella docs</title>"
                + "<meta http-equiv=\"refresh\" content=\"0; url=" + to + "\">"
                + "<link rel=\"canonical\" href=\"" + to + "\"></head>"
                + "<body><a href=\"" + to + "\">Huella docs</a></body></html>\n";
    }

    static String h(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String read(Path p) throws IOException {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }

    private static void write(Path p, String s) throws IOException {
        Files.createDirectories(p.toAbsolutePath().getParent());
        Files.write(p, s.getBytes(StandardCharsets.UTF_8));
    }

    private static void copy(Path from, Path to) throws IOException {
        Files.createDirectories(to.toAbsolutePath().getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void delete(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> all = Files.walk(dir)) {
            List<Path> paths = all.collect(Collectors.toList());
            for (int i = paths.size() - 1; i >= 0; i--) Files.delete(paths.get(i));
        }
    }
}
