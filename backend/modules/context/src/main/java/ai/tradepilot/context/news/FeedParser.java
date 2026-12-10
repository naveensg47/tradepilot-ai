package ai.tradepilot.context.news;

import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.context.http.FeedException;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Reads headlines from an RSS 2.0 or Atom feed. Pure: bytes in, headlines out.
 *
 * <p>Feeds come from the internet, so the XML parser is locked down: no DOCTYPE, no external
 * entities or schemas (prevents XXE and "billion laughs" attacks). Items without a title or a
 * readable date are skipped rather than failing the whole feed.
 */
final class FeedParser {

  /** Longest title kept; longer ones are cut, as no real headline is this long. */
  static final int MAX_TITLE = 200;

  /** Not instantiable. */
  private FeedParser() {}

  /**
   * Parses one feed.
   *
   * @param xml the feed body
   * @param source publisher name to put on each headline
   * @return headlines in feed order
   * @throws FeedException when the body is not well-formed XML
   */
  static List<NewsHeadline> parse(byte[] xml, String source) {
    Document doc;
    try {
      doc = secureBuilder().parse(new ByteArrayInputStream(xml));
    } catch (Exception e) {
      throw new FeedException("Feed " + source + " is not valid RSS/Atom: " + e.getMessage(), e);
    }
    List<NewsHeadline> out = new ArrayList<>();
    NodeList items = doc.getElementsByTagName("item");
    boolean atom = items.getLength() == 0;
    if (atom) {
      items = doc.getElementsByTagNameNS("*", "entry");
    }
    for (int i = 0; i < items.getLength(); i++) {
      Element item = (Element) items.item(i);
      String title = text(item, "title");
      Instant at =
          atom
              ? date(first(text(item, "published"), text(item, "updated")))
              : date(first(text(item, "pubDate"), text(item, "date")));
      if (title == null || title.isBlank() || at == null) {
        continue;
      }
      String clean = title.strip().replaceAll("\\s+", " ");
      if (clean.length() > MAX_TITLE) {
        clean = clean.substring(0, MAX_TITLE);
      }
      out.add(new NewsHeadline(clean, source, atom ? atomLink(item) : text(item, "link"), at));
    }
    return out;
  }

  /** A document builder that refuses DOCTYPEs and external resources. */
  private static DocumentBuilder secureBuilder() throws Exception {
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    f.setNamespaceAware(true);
    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    f.setFeature("http://xml.org/sax/features/external-general-entities", false);
    f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    f.setXIncludeAware(false);
    f.setExpandEntityReferences(false);
    return f.newDocumentBuilder();
  }

  /** Text of the first direct child with this local name, or {@code null}. */
  private static String text(Element parent, String localName) {
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element e && localName.equals(localName(e))) {
        return e.getTextContent();
      }
    }
    return null;
  }

  /** The href of an Atom entry's alternate link, or its first link. */
  private static String atomLink(Element entry) {
    String any = null;
    for (Node n = entry.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element e && "link".equals(localName(e))) {
        String href = e.getAttribute("href");
        String rel = e.getAttribute("rel");
        if (rel.isEmpty() || "alternate".equals(rel)) {
          return href;
        }
        any = any == null ? href : any;
      }
    }
    return any;
  }

  /** Local name whether or not the parser kept namespaces. */
  private static String localName(Element e) {
    return e.getLocalName() != null ? e.getLocalName() : e.getTagName();
  }

  /** The first non-blank value. */
  private static String first(String a, String b) {
    return a != null && !a.isBlank() ? a : b;
  }

  /** Parses RFC 1123 (RSS) or ISO 8601 (Atom, Dublin Core) dates; {@code null} if neither. */
  static Instant date(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String v = value.strip();
    try {
      return ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
    } catch (DateTimeParseException ignored) {
      // not RFC 1123; try ISO below
    }
    try {
      return OffsetDateTime.parse(v).toInstant();
    } catch (DateTimeParseException ignored) {
      return null;
    }
  }
}
