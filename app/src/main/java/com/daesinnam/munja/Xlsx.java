package com.daesinnam.munja;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 바깥 라이브러리 없이 엑셀 파일(.xlsx)을 만듭니다. 글자는 모두 글자 칸으로 넣어, 문자 내용이 수식으로 실행되지 않습니다. */
final class Xlsx {
    static final int TEXT = 0, HEAD = 1, TIME = 2, MONEY = 3, WRAP = 4, TOTAL = 5, TOTAL_TEXT = 6;

    static final class Formula {
        final String f; final long value;
        Formula(String f, long value) { this.f = f; this.value = value; }
    }
    static final class Date { final long ms; Date(long ms) { this.ms = ms; } }

    static final class Sheet {
        final String name; final String[] head; final int[] width; final int[] style;
        final List<Object[]> rows = new ArrayList<>();
        Object[] total;
        Sheet(String name, String[] head, int[] width, int[] style) {
            this.name = name; this.head = head; this.width = width; this.style = style;
        }
    }

    private Xlsx() { }

    static void write(OutputStream os, List<Sheet> sheets) throws IOException {
        ZipOutputStream z = new ZipOutputStream(new java.io.BufferedOutputStream(os, 1 << 16));
        StringBuilder ct = new StringBuilder(X + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        StringBuilder wb = new StringBuilder(X + "<workbook xmlns=\"" + NS + "\" xmlns:r=\"" + R + "\"><bookViews><workbookView activeTab=\"0\"/></bookViews><sheets>");
        StringBuilder rel = new StringBuilder(X + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < sheets.size(); i++) {
            Sheet s = sheets.get(i);
            int n = i + 1;
            ct.append("<Override PartName=\"/xl/worksheets/sheet").append(n).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            wb.append("<sheet name=\"").append(esc(s.name)).append("\" sheetId=\"").append(n).append("\" r:id=\"rId").append(n).append("\"/>");
            rel.append("<Relationship Id=\"rId").append(n).append("\" Type=\"").append(R).append("/worksheet\" Target=\"worksheets/sheet").append(n).append(".xml\"/>");
            names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i).append("\" hidden=\"1\">'").append(esc(s.name)).append("'!$A$1:$")
                    .append(col(s.head.length - 1)).append('$').append(s.rows.size() + 1).append("</definedName>");
        }
        ct.append("</Types>");
        wb.append("</sheets><definedNames>").append(names).append("</definedNames><calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>");
        rel.append("<Relationship Id=\"rId").append(sheets.size() + 1).append("\" Type=\"").append(R).append("/styles\" Target=\"styles.xml\"/></Relationships>");
        put(z, "[Content_Types].xml", ct);
        put(z, "_rels/.rels", X + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"" + R + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
        put(z, "xl/workbook.xml", wb);
        put(z, "xl/_rels/workbook.xml.rels", rel);
        put(z, "xl/styles.xml", STYLES);
        for (int i = 0; i < sheets.size(); i++) sheet(z, "xl/worksheets/sheet" + (i + 1) + ".xml", sheets.get(i), i == 0);
        z.finish();
        z.flush();   // 버퍼에 남은 것까지 모두 파일로
    }

    private static void sheet(ZipOutputStream z, String path, Sheet s, boolean first) throws IOException {
        z.putNextEntry(new ZipEntry(path));
        StringBuilder b = new StringBuilder(1 << 16);
        b.append(X).append("<worksheet xmlns=\"").append(NS).append("\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView workbookViewId=\"0\"").append(first ? " tabSelected=\"1\"" : "")
                .append("><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/><selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"17\"/><cols>");
        for (int c = 0; c < s.width.length; c++)
            b.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"").append(s.width[c]).append("\" customWidth=\"1\"/>");
        b.append("</cols><sheetData>");
        b.append("<row r=\"1\" ht=\"22\" customHeight=\"1\">");
        for (int c = 0; c < s.head.length; c++) cell(b, c, 1, s.head[c], HEAD);
        b.append("</row>");
        int r = 1;
        for (Object[] row : s.rows) {
            r++;
            b.append("<row r=\"").append(r).append("\">");
            for (int c = 0; c < row.length; c++) cell(b, c, r, row[c], s.style[c]);
            b.append("</row>");
            if (b.length() > 1 << 16) { z.write(b.toString().getBytes(StandardCharsets.UTF_8)); b.setLength(0); }
        }
        if (s.total != null) {
            r++;
            b.append("<row r=\"").append(r).append("\">");
            for (int c = 0; c < s.total.length; c++) cell(b, c, r, s.total[c], s.total[c] instanceof String ? TOTAL_TEXT : TOTAL);
            b.append("</row>");
        }
        b.append("</sheetData><autoFilter ref=\"A1:").append(col(s.head.length - 1)).append(s.rows.size() + 1).append("\"/><pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/><pageSetup paperSize=\"9\" orientation=\"landscape\" fitToHeight=\"0\"/></worksheet>");
        z.write(b.toString().getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static void cell(StringBuilder b, int c, int r, Object v, int style) {
        if (v == null || "".equals(v)) return;
        b.append("<c r=\"").append(col(c)).append(r).append("\" s=\"").append(style).append('"');
        if (v instanceof Date) b.append("><v>").append(serial(((Date) v).ms)).append("</v></c>");
        else if (v instanceof Number) b.append("><v>").append(v).append("</v></c>");
        else if (v instanceof Formula) b.append("><f>").append(esc(((Formula) v).f)).append("</f><v>").append(((Formula) v).value).append("</v></c>");
        else b.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(v.toString())).append("</t></is></c>");
    }

    /** 1970-01-01을 25569로 세는 엑셀 날짜 숫자 (휴대폰 시간대 기준, 분 단위까지) */
    static double serial(long ms) {
        long local = ms + TimeZone.getDefault().getOffset(ms);
        return 25569 + Math.floorDiv(local, 60000L) / 1440.0;
    }

    static String col(int c) {
        String s = "";
        for (c++; c > 0; c = (c - 1) / 26) s = (char) ('A' + (c - 1) % 26) + s;
        return s;
    }

    /** XML에 못 넣는 글자(제어 문자 · 짝 없는 이모지 조각)를 빼고, 엑셀 한 칸 한도(32,767자)에 맞춤 */
    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i), w = Character.charCount(cp);
            i += w;
            if ((cp < 32 && cp != '\n' && cp != '\t') || (cp >= 0xD800 && cp <= 0xDFFF) || cp == 0xFFFE || cp == 0xFFFF) continue;
            if (n + w > 32767) break;
            n += w;
            if (cp == '&') b.append("&amp;");
            else if (cp == '<') b.append("&lt;");
            else if (cp == '>') b.append("&gt;");
            else if (cp == '"') b.append("&quot;");
            else b.appendCodePoint(cp);
        }
        return b.toString();
    }

    private static void put(ZipOutputStream z, String path, CharSequence s) throws IOException {
        z.putNextEntry(new ZipEntry(path));
        z.write(s.toString().getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static final String X = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String TOP = "applyAlignment=\"1\"><alignment vertical=\"top\"/></xf>";
    private static final String STYLES = X + "<styleSheet xmlns=\"" + NS + "\"><numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"yyyy\\-mm\\-dd\\ hh:mm\"/></numFmts>"
            + "<fonts count=\"3\"><font><sz val=\"11\"/><name val=\"맑은 고딕\"/></font><font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"맑은 고딕\"/></font><font><b/><sz val=\"11\"/><name val=\"맑은 고딕\"/></font></fonts>"
            + "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF2F55C8\"/></patternFill></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE9EEFB\"/></patternFill></fill></fills>"
            + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"7\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" " + TOP
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"
            + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"top\"/></xf>"
            + "<xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" " + TOP
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
            + "<xf numFmtId=\"3\" fontId=\"2\" fillId=\"3\" borderId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\"/>"
            + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"3\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\"/>"
            + "</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
}
