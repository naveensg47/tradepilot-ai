package ai.tradepilot.journal.owntrades;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A small CSV reader: a header row, quoted values, and access by column name, so a column Delta
 * adds or moves does not matter.
 */
final class CsvTable {

  private final Map<String, Integer> columns = new HashMap<>();
  private final List<List<String>> rows;

  /**
   * @param text the whole file
   */
  CsvTable(String text) {
    List<List<String>> all = parse(text.startsWith("\uFEFF") ? text.substring(1) : text);
    List<String> header = all.isEmpty() ? List.of() : all.getFirst();
    for (int i = 0; i < header.size(); i++) {
      columns.putIfAbsent(header.get(i).strip(), i);
    }
    this.rows = all.isEmpty() ? List.of() : all.subList(1, all.size());
  }

  /** The column names. */
  Set<String> header() {
    return columns.keySet();
  }

  /** Number of rows below the header. */
  int size() {
    return rows.size();
  }

  /**
   * One value.
   *
   * @param row row number, 0 is the first below the header
   * @param column column name; must be in the header
   * @return the value without spaces around it; empty when the row is too short
   */
  String get(int row, String column) {
    List<String> values = rows.get(row);
    int index = columns.get(column);
    return index < values.size() ? values.get(index).strip() : "";
  }

  /** Splits the text into rows of values; blank lines are left out. */
  private static List<List<String>> parse(String text) {
    List<List<String>> result = new ArrayList<>();
    List<String> row = new ArrayList<>();
    StringBuilder value = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (quoted) {
        if (c != '"') {
          value.append(c);
        } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
          value.append('"');
          i++;
        } else {
          quoted = false;
        }
      } else if (c == '"') {
        quoted = true;
      } else if (c == ',') {
        row.add(value.toString());
        value.setLength(0);
      } else if (c == '\n') {
        endRow(result, row, value);
        row = new ArrayList<>();
      } else if (c != '\r') {
        value.append(c);
      }
    }
    endRow(result, row, value);
    return result;
  }

  /** Finishes a row, unless the line was blank. */
  private static void endRow(List<List<String>> rows, List<String> row, StringBuilder value) {
    if (row.isEmpty() && value.toString().isBlank()) {
      value.setLength(0);
      return;
    }
    row.add(value.toString());
    value.setLength(0);
    rows.add(row);
  }
}
