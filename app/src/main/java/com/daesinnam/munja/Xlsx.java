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
    static final int TEXT = 0, HEAD = 1, TIME = 2, MONEY = 3, WRAP = 4, TOTAL = 5, TOTAL_TEXT = 6, DAY = 7, CLOCK = 8, HEAD_NUM = 9, MEMO = 10, MEMO_HEAD = 11;

    static final class Formula {
        final String f; final long value;
        Formula(String f, long value) { this.f = f; this.value = value; }
    }
    static final class Date { final long ms; Date(long ms) { this.ms = ms; } }
    /** 날짜만(day) 또는 시각만 */
    static final class Part { final long ms; final boolean day; Part(long ms, boolean day) { this.ms = ms; this.day = day; } }

    /** 그래프 하나. 값은 다른 시트의 칸을 가리켜, 그 칸을 고치면 그래프도 바뀜 */
    static final class Chart {
        String title; boolean line;
        Sheet from; int cat; int[] cols; String[] names, colors;
    }

    static final class Sheet {
        final String name; final String[] head; final int[] width; final int[] style;
        final List<Object[]> rows = new ArrayList<>();
        Object[] total;
        final List<Chart> charts = new ArrayList<>();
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
        int charts = 0;
        for (int i = 0; i < sheets.size(); i++) {
            Sheet s = sheets.get(i);
            int n = i + 1;
            ct.append("<Override PartName=\"/xl/worksheets/sheet").append(n).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            wb.append("<sheet name=\"").append(esc(s.name)).append("\" sheetId=\"").append(n).append("\" r:id=\"rId").append(n).append("\"/>");
            rel.append("<Relationship Id=\"rId").append(n).append("\" Type=\"").append(R).append("/worksheet\" Target=\"worksheets/sheet").append(n).append(".xml\"/>");
            if (!s.charts.isEmpty()) {
                ct.append("<Override PartName=\"/xl/drawings/drawing").append(n).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>");
                for (int k = 0; k < s.charts.size(); k++)
                    ct.append("<Override PartName=\"/xl/charts/chart").append(++charts).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawingml.chart+xml\"/>");
            }
            if (s.head.length > 0) names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i).append("\" hidden=\"1\">'").append(esc(s.name)).append("'!$A$1:$")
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
        for (int i = 0; i < sheets.size(); i++) sheet(z, "xl/worksheets/sheet" + (i + 1) + ".xml", sheets.get(i), i + 1);
        int c = 0;
        for (int i = 0; i < sheets.size(); i++) c = drawing(z, sheets.get(i), i + 1, c);
        z.finish();
        z.flush();   // 버퍼에 남은 것까지 모두 파일로
    }

    private static void sheet(ZipOutputStream z, String path, Sheet s, int no) throws IOException {
        z.putNextEntry(new ZipEntry(path));
        StringBuilder b = new StringBuilder(1 << 16);
        b.append(X).append("<worksheet xmlns=\"").append(NS).append("\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView workbookViewId=\"0\"").append(no == 1 ? " tabSelected=\"1\"" : "")
                .append(s.head.length == 0 ? " showGridLines=\"0\"/>" : "><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/><selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/></sheetView>")
                .append("</sheetViews><sheetFormatPr defaultRowHeight=\"17\"/>");
        if (s.width.length > 0) b.append("<cols>");
        for (int c = 0; c < s.width.length; c++)
            b.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"").append(s.width[c]).append("\" customWidth=\"1\"/>");
        if (s.width.length > 0) b.append("</cols>");
        b.append("<sheetData>");
        if (s.head.length > 0) b.append("<row r=\"1\" ht=\"22\" customHeight=\"1\">");
        for (int c = 0; c < s.head.length; c++) cell(b, c, 1, s.head[c], s.style[c] == MONEY ? HEAD_NUM : s.style[c] == MEMO ? MEMO_HEAD : HEAD);
        if (s.head.length > 0) b.append("</row>");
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
        b.append("</sheetData>");
        if (s.head.length > 0) b.append("<autoFilter ref=\"A1:").append(col(s.head.length - 1)).append(s.rows.size() + 1).append("\"/>");
        b.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/><pageSetup paperSize=\"9\" orientation=\"landscape\" fitToHeight=\"0\"/>");
        // 전화번호 · 계좌번호는 일부러 글자로 넣은 것이라, 칸 구석의 초록색 "숫자가 글자로 저장됨" 표시를 끔
        if (s.head.length > 0) b.append("<ignoredErrors><ignoredError sqref=\"A1:").append(col(s.head.length - 1)).append(r).append("\" numberStoredAsText=\"1\"/></ignoredErrors>");
        if (!s.charts.isEmpty()) b.append("<drawing r:id=\"rId1\" xmlns:r=\"").append(R).append("\"/>");
        b.append("</worksheet>");
        z.write(b.toString().getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static void cell(StringBuilder b, int c, int r, Object v, int style) {
        if (v == null || "".equals(v)) return;
        b.append("<c r=\"").append(col(c)).append(r).append("\" s=\"").append(style).append('"');
        if (v instanceof Date) b.append("><v>").append(serial(((Date) v).ms)).append("</v></c>");
        else if (v instanceof Part) {
            double d = serial(((Part) v).ms), day = Math.floor(d + 1e-9);
            b.append("><v>").append(((Part) v).day ? day : Math.max(0, d - day)).append("</v></c>");
        }
        else if (v instanceof Number) b.append("><v>").append(v).append("</v></c>");
        else if (v instanceof Formula) b.append("><f>").append(esc(((Formula) v).f)).append("</f><v>").append(((Formula) v).value).append("</v></c>");
        else b.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(v.toString())).append("</t></is></c>");
    }

    private static final String C_NS = "http://schemas.openxmlformats.org/drawingml/2006/chart", A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main";
    private static final String RELS = Xlsx.X + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">";

    private static int drawing(ZipOutputStream z, Sheet s, int no, int chart) throws IOException {
        if (s.charts.isEmpty()) return chart;
        put(z, "xl/worksheets/_rels/sheet" + no + ".xml.rels", RELS + "<Relationship Id=\"rId1\" Type=\"" + R + "/drawing\" Target=\"../drawings/drawing" + no + ".xml\"/></Relationships>");
        StringBuilder d = new StringBuilder(X + "<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"" + A_NS + "\">");
        StringBuilder rel = new StringBuilder(RELS);
        int row = 1;
        for (int k = 1; k <= s.charts.size(); k++, row += 18) {
            chart++;
            d.append("<xdr:twoCellAnchor><xdr:from><xdr:col>0</xdr:col><xdr:colOff>120000</xdr:colOff><xdr:row>").append(row).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>14</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>").append(row + 17)
                    .append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=\"\"><xdr:nvGraphicFramePr><xdr:cNvPr id=\"").append(k + 1).append("\" name=\"").append(esc(s.charts.get(k - 1).title))
                    .append("\"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr><xdr:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></xdr:xfrm><a:graphic><a:graphicData uri=\"").append(C_NS)
                    .append("\"><c:chart xmlns:c=\"").append(C_NS).append("\" xmlns:r=\"").append(R).append("\" r:id=\"rId").append(k).append("\"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor>");
            rel.append("<Relationship Id=\"rId").append(k).append("\" Type=\"").append(R).append("/chart\" Target=\"../charts/chart").append(chart).append(".xml\"/>");
            put(z, "xl/charts/chart" + chart + ".xml", chart(s.charts.get(k - 1)));
        }
        put(z, "xl/drawings/drawing" + no + ".xml", d.append("</xdr:wsDr>"));
        put(z, "xl/drawings/_rels/drawing" + no + ".xml.rels", rel.append("</Relationships>"));
        return chart;
    }

    private static String chart(Chart c) {
        String gray = "<a:solidFill><a:srgbClr val=\"5B6580\"/></a:solidFill>";
        String text = "<c:txPr><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"900\">" + gray + "</a:defRPr></a:pPr><a:endParaRPr lang=\"ko-KR\"/></a:p></c:txPr>";
        int n = c.from.rows.size();
        boolean dates = n > 0 && c.from.rows.get(0)[c.cat] instanceof Part;
        StringBuilder b = new StringBuilder(X + "<c:chartSpace xmlns:c=\"" + C_NS + "\" xmlns:a=\"" + A_NS + "\" xmlns:r=\"" + R + "\"><c:roundedCorners val=\"0\"/><c:chart><c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"1300\" b=\"1\"/></a:pPr><a:r><a:rPr lang=\"ko-KR\" sz=\"1300\" b=\"1\"/><a:t>")
                .append(esc(c.title)).append("</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title><c:autoTitleDeleted val=\"0\"/><c:plotArea><c:layout/>")
                .append(c.line ? "<c:lineChart><c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>" : "<c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>");
        for (int i = 0; i < c.cols.length; i++) {
            String fill = "<a:solidFill><a:srgbClr val=\"" + c.colors[i] + "\"/></a:solidFill>";
            b.append("<c:ser><c:idx val=\"").append(i).append("\"/><c:order val=\"").append(i).append("\"/><c:tx><c:strRef><c:f>").append(ref(c.from, c.cols[i], 1, 1))
                    .append("</c:f><c:strCache><c:ptCount val=\"1\"/><c:pt idx=\"0\"><c:v>").append(esc(c.names[i])).append("</c:v></c:pt></c:strCache></c:strRef></c:tx><c:spPr>")
                    .append(c.line ? "<a:ln w=\"25400\" cap=\"rnd\">" + fill + "<a:round/></a:ln>" : fill).append("</c:spPr>")
                    .append(c.line ? "<c:marker><c:symbol val=\"none\"/></c:marker>" : "<c:invertIfNegative val=\"0\"/>");
            b.append("<c:cat>").append(dates ? "<c:numRef>" : "<c:strRef>").append("<c:f>").append(ref(c.from, c.cat, 2, n + 1)).append("</c:f>")
                    .append(dates ? "<c:numCache><c:formatCode>m\\/d</c:formatCode>" : "<c:strCache>").append("<c:ptCount val=\"").append(n).append("\"/>");
            for (int r = 0; r < n; r++) {
                Object v = c.from.rows.get(r)[c.cat];
                b.append("<c:pt idx=\"").append(r).append("\"><c:v>").append(dates ? "" + (long) Math.floor(serial(((Part) v).ms) + 1e-9) : esc(v.toString())).append("</c:v></c:pt>");
            }
            b.append(dates ? "</c:numCache></c:numRef>" : "</c:strCache></c:strRef>").append("</c:cat><c:val><c:numRef><c:f>").append(ref(c.from, c.cols[i], 2, n + 1))
                    .append("</c:f><c:numCache><c:formatCode>#,##0</c:formatCode><c:ptCount val=\"").append(n).append("\"/>");
            for (int r = 0; r < n; r++) {
                Object v = c.from.rows.get(r)[c.cols[i]];
                if (v == null) continue;
                b.append("<c:pt idx=\"").append(r).append("\"><c:v>").append(v instanceof Formula ? ((Formula) v).value : v).append("</c:v></c:pt>");
            }
            b.append("</c:numCache></c:numRef></c:val>").append(c.line ? "<c:smooth val=\"0\"/>" : "").append("</c:ser>");
        }
        b.append(c.line ? "<c:marker val=\"1\"/><c:axId val=\"1\"/><c:axId val=\"2\"/></c:lineChart>" : "<c:gapWidth val=\"60\"/><c:overlap val=\"-5\"/><c:axId val=\"1\"/><c:axId val=\"2\"/></c:barChart>")
                .append("<c:catAx><c:axId val=\"1\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"b\"/><c:numFmt formatCode=\"").append(dates ? "m\\/d" : "General")
                .append("\" sourceLinked=\"0\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"low\"/><c:spPr><a:ln w=\"9525\"><a:solidFill><a:srgbClr val=\"B8C0D4\"/></a:solidFill></a:ln></c:spPr>").append(text)
                .append("<c:crossAx val=\"2\"/><c:crosses val=\"autoZero\"/><c:auto val=\"0\"/><c:lblAlgn val=\"ctr\"/><c:lblOffset val=\"100\"/>").append(n > 16 ? "<c:tickLblSkip val=\"" + (n + 15) / 16 + "\"/>" : "").append("<c:noMultiLvlLbl val=\"1\"/></c:catAx>")
                .append("<c:valAx><c:axId val=\"2\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"l\"/><c:majorGridlines><c:spPr><a:ln w=\"6350\"><a:solidFill><a:srgbClr val=\"E3E7F0\"/></a:solidFill></a:ln></c:spPr></c:majorGridlines><c:numFmt formatCode=\"#,##0\" sourceLinked=\"0\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"nextTo\"/><c:spPr><a:ln><a:noFill/></a:ln></c:spPr>").append(text)
                .append("<c:crossAx val=\"1\"/><c:crosses val=\"autoZero\"/></c:valAx></c:plotArea>")
                .append(c.cols.length > 1 ? "<c:legend><c:legendPos val=\"t\"/><c:overlay val=\"0\"/></c:legend>" : "")
                .append("<c:plotVisOnly val=\"1\"/><c:dispBlanksAs val=\"gap\"/></c:chart><c:spPr><a:solidFill><a:srgbClr val=\"FFFFFF\"/></a:solidFill><a:ln w=\"9525\"><a:solidFill><a:srgbClr val=\"DDE2EE\"/></a:solidFill></a:ln></c:spPr></c:chartSpace>");
        return b.toString();
    }

    private static String ref(Sheet s, int c, int r1, int r2) {
        String x = "'" + esc(s.name) + "'!$" + col(c) + "$" + r1;
        return r1 == r2 ? x : x + ":$" + col(c) + "$" + r2;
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
    private static final String STYLES = X + "<styleSheet xmlns=\"" + NS + "\"><numFmts count=\"3\"><numFmt numFmtId=\"164\" formatCode=\"yyyy\\-mm\\-dd\\ hh:mm\"/><numFmt numFmtId=\"165\" formatCode=\"yyyy\\-mm\\-dd\"/><numFmt numFmtId=\"166\" formatCode=\"hh:mm\"/></numFmts>"
            + "<fonts count=\"3\"><font><sz val=\"11\"/><name val=\"맑은 고딕\"/></font><font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"맑은 고딕\"/></font><font><b/><sz val=\"11\"/><name val=\"맑은 고딕\"/></font></fonts>"
            + "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF2F55C8\"/></patternFill></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE9EEFB\"/></patternFill></fill></fills>"
            + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"12\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" " + TOP
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"
            + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"top\"/></xf>"
            + "<xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" " + TOP
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
            + "<xf numFmtId=\"3\" fontId=\"2\" fillId=\"3\" borderId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\"/>"
            + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"3\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\"/>"
            + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"top\"/></xf>"
            + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"top\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"top\" indent=\"1\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" indent=\"1\"/></xf>"
            + "</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
}
