package io.github.seadmustafa.citedrag.ingestion;

import io.github.seadmustafa.citedrag.ingestion.Layout.Block;
import io.github.seadmustafa.citedrag.ingestion.Layout.Heading;
import io.github.seadmustafa.citedrag.ingestion.Layout.Row;
import io.github.seadmustafa.citedrag.ingestion.Layout.Table;
import io.github.seadmustafa.citedrag.ingestion.Layout.Text;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.parser.Parser;

final class MarkdownParser {
  Layout parse(byte[] file) {
    var text = new String(file, StandardCharsets.UTF_8);
    if (text.startsWith("\ufeff")) text = text.substring(1);
    var blocks = new ArrayList<Block>();
    read(Parser.builder().extensions(List.of(TablesExtension.create())).build().parse(text), "", blocks);
    if (blocks.isEmpty()) throw new Unreadable("The file is empty.");
    return Typesetter.set(List.of(blocks), false);
  }

  private void read(Node parent, String mark, List<Block> blocks) {
    for (var node = parent.getFirstChild(); node != null; node = node.getNext()) {
      switch (node) {
        case org.commonmark.node.Heading h -> add(blocks, new Heading(h.getLevel(), Layout.clean(words(h))));
        case Paragraph p -> { text(blocks, mark + words(p)); mark = ""; }
        case FencedCodeBlock c -> text(blocks, c.getLiteral());
        case IndentedCodeBlock c -> text(blocks, c.getLiteral());
        case HtmlBlock h -> text(blocks, h.getLiteral().replaceAll("<[^>]*>", " "));
        case TableBlock t -> table(blocks, t);
        case BulletList l -> read(l, "• ", blocks);
        case OrderedList l -> {
          int n = l.getMarkerStartNumber() == null ? 1 : l.getMarkerStartNumber();
          for (var item = l.getFirstChild(); item != null; item = item.getNext()) read(item, n++ + ". ", blocks);
        }
        case ListItem i -> read(i, mark, blocks);
        default -> read(node, mark, blocks);
      }
    }
  }

  private static void add(List<Block> blocks, Heading h) { if (!h.text().isEmpty()) blocks.add(h); }
  private static void text(List<Block> blocks, String text) {
    var clean = Layout.clean(text);
    if (!clean.isEmpty()) blocks.add(new Text(clean, List.of()));
  }
  private static void table(List<Block> blocks, TableBlock table) {
    var rows = new ArrayList<Row>();
    for (var part = table.getFirstChild(); part != null; part = part.getNext())
      for (var row = part.getFirstChild(); row instanceof TableRow; row = row.getNext()) {
        var cells = new ArrayList<String>();
        for (var cell = row.getFirstChild(); cell != null; cell = cell.getNext()) cells.add(Layout.clean(words(cell)));
        rows.add(new Row(cells, null));
      }
    blocks.add(new Table(rows));
  }

  private static String words(Node node) {
    var out = new StringBuilder();
    for (var child = node.getFirstChild(); child != null; child = child.getNext())
      out.append(switch (child) {
        case org.commonmark.node.Text t -> t.getLiteral();
        case Code c -> c.getLiteral();
        case SoftLineBreak _, HardLineBreak _ -> " ";
        default -> words(child);
      });
    return out.toString();
  }
}
