--[[
Pandoc Lua filter for the design documents.
1. Sizes table columns by their content (pandoc would otherwise make pipe-table columns equal).
2. Writes a contents list (level 1 and 2 headings) after the title block, then starts the body
   on a new page. A static list is used instead of a Word TOC field because fields stay empty
   until Word updates them, and other viewers (LibreOffice, Google Docs, previews) often never do.
]]

--- Returns the longest text length of column i across the header and body rows.
local function column_length(tbl, i)
  local longest = 4
  local function scan(rows)
    for _, row in ipairs(rows) do
      local cell = row.cells[i]
      if cell then
        local len = utf8.len(pandoc.utils.stringify(cell.contents)) or 0
        if len > longest then longest = len end
      end
    end
  end
  scan(tbl.head.rows)
  for _, body in ipairs(tbl.bodies) do scan(body.body) end
  return longest
end

--- Gives each column a width proportional to its (capped) content length.
function Table(tbl)
  local weights, total = {}, 0
  for i = 1, #tbl.colspecs do
    local w = math.max(math.min(column_length(tbl, i), 70), 16) + 8
    weights[i] = w
    total = total + w
  end
  for i, spec in ipairs(tbl.colspecs) do
    tbl.colspecs[i] = { spec[1], weights[i] / total }
  end
  return tbl
end

--- Builds the contents page from the document's headings.
function Pandoc(doc)
  local items = {}
  local numbers = { 0, 0 }
  for _, block in ipairs(doc.blocks) do
    if block.t == "Header" and block.level <= 2 then
      local label
      if block.level == 1 then
        numbers[1], numbers[2] = numbers[1] + 1, 0
        label = string.format("%d.  %s", numbers[1], pandoc.utils.stringify(block.content))
        items[#items + 1] = pandoc.Para({ pandoc.Strong(label) })
      else
        numbers[2] = numbers[2] + 1
        label = string.format("      %d.%d  %s", numbers[1], numbers[2], pandoc.utils.stringify(block.content))
        items[#items + 1] = pandoc.Plain({ pandoc.Str(label) })
      end
    end
  end
  local title = pandoc.Para({ pandoc.Strong("Contents") })
  local page_break = pandoc.RawBlock("openxml", '<w:p><w:r><w:br w:type="page"/></w:r></w:p>')
  local blocks = { title }
  for _, item in ipairs(items) do blocks[#blocks + 1] = item end
  blocks[#blocks + 1] = page_break
  for _, block in ipairs(doc.blocks) do blocks[#blocks + 1] = block end
  doc.blocks = blocks
  return doc
end
