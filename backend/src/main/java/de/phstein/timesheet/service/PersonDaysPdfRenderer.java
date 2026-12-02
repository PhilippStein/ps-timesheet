package de.phstein.timesheet.service;

import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.ListItem;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import de.phstein.timesheet.config.ProjectConfig;
import de.phstein.timesheet.model.TimesheetDayDTO;
import de.phstein.timesheet.model.TimesheetMonthDTO;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.awt.Color;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@ApplicationScoped
public class PersonDaysPdfRenderer {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("EEEE,\ndd.MM.yyyy", Locale.GERMAN);
    private static final Color GRID_COLOR = new Color(100, 100, 100);
    private static final Color HEADER_BG_COLOR = new Color(238, 238, 238); // #EEEEEE

    @Inject
    PdfFontService pdfFontService;

    public void render(Document document, TimesheetMonthDTO monthDTO, ProjectConfig projectConfig) throws Exception {
        Font fontRegular = pdfFontService.getRegularFont(10f);
        Font fontBold = pdfFontService.getBoldFont(10f);

        // Header / Title: "Leistungsschein <Monat> <Jahr>" in 11pt Bold
        String monthName = Month.of(monthDTO.getMonth()).getDisplayName(TextStyle.FULL, Locale.GERMAN);
        Paragraph title = new Paragraph("Leistungsschein " + monthName + " " + monthDTO.getYear(), fontBold);
        title.setSpacingAfter(10f);
        document.add(title);

        List<String> taskColumns = monthDTO.getTaskColumns() != null ? monthDTO.getTaskColumns() : new ArrayList<>();
        int totalCols = 1 + taskColumns.size() + 2; // Datum + Tasks + Tätigkeit + Ort

        PdfPTable table = new PdfPTable(totalCols);
        table.setWidthPercentage(100f);
        table.setHeaderRows(1);

        // Calculate relative widths: keep task columns and location as narrow as possible, max space for Tätigkeit
        float datumWidth = 14f;
        float taskWidth = 7f;
        float ortWidth = 11f;
        float taetigkeitWidth = 100f - datumWidth - ortWidth - (taskWidth * taskColumns.size());
        if (taetigkeitWidth < 30f) {
            taetigkeitWidth = 30f;
        }

        float[] widths = new float[totalCols];
        widths[0] = datumWidth; // Datum
        for (int i = 0; i < taskColumns.size(); i++) {
            widths[1 + i] = taskWidth; // Each task
        }
        widths[1 + taskColumns.size()] = taetigkeitWidth; // Tätigkeit
        widths[2 + taskColumns.size()] = ortWidth; // Ort
        table.setWidths(widths);

        // Header cells
        table.addCell(createHeaderCell("Datum", fontBold, Element.ALIGN_CENTER));
        for (String task : taskColumns) {
            table.addCell(createHeaderCell(task, fontBold, Element.ALIGN_CENTER));
        }
        table.addCell(createHeaderCell("Tätigkeit", fontBold, Element.ALIGN_CENTER));
        table.addCell(createHeaderCell("Ort", fontBold, Element.ALIGN_CENTER));

        // Rows
        Map<String, Double> taskSums = new HashMap<>();
        double totalPtSum = 0.0;

        for (TimesheetDayDTO day : monthDTO.getDays()) {
            // Datum: "Montag,\n05.10.2026"
            String dateStr = day.getDate();
            if (dateStr != null && !dateStr.isBlank()) {
                try {
                    LocalDate ld = LocalDate.parse(dateStr);
                    dateStr = ld.format(DATE_FORMATTER);
                } catch (Exception ignored) {
                }
            } else {
                dateStr = "";
            }
            table.addCell(createBodyCell(dateStr, fontRegular, Element.ALIGN_RIGHT));

            // Task allocations
            for (String task : taskColumns) {
                Double pt = day.getTaskAllocations() != null ? day.getTaskAllocations().get(task) : null;
                if (pt != null && pt > 0.0) {
                    taskSums.put(task, taskSums.getOrDefault(task, 0.0) + pt);
                    totalPtSum += pt;
                    table.addCell(createBodyCell(formatPt(pt), fontRegular, Element.ALIGN_CENTER));
                } else {
                    table.addCell(createBodyCell("", fontRegular, Element.ALIGN_CENTER));
                }
            }

            // Tätigkeit (Notes rendered as bullet list)
            table.addCell(createNotesCell(day.getNotesList(), fontRegular));

            // Ort (Location or Status)
            String loc = day.getLocation();
            if ((loc == null || loc.isBlank()) && day.getStatus() != null) {
                loc = day.getStatus().getDisplayName();
            }
            table.addCell(createBodyCell(loc != null ? loc : "", fontRegular, Element.ALIGN_LEFT));
        }

        // Table Footer 1: Task column sums
        PdfPCell sumLabelCell = new PdfPCell(new Phrase("Summe", fontBold));
        sumLabelCell.setPadding(4f);
        sumLabelCell.setPaddingBottom(7f);
        sumLabelCell.setBorderColor(GRID_COLOR);
        sumLabelCell.setHorizontalAlignment(Element.ALIGN_LEFT);
        sumLabelCell.setBackgroundColor(HEADER_BG_COLOR);
        table.addCell(sumLabelCell);

        for (String task : taskColumns) {
            Double sum = taskSums.get(task);
            PdfPCell taskSumCell = new PdfPCell(new Phrase(sum != null && sum > 0.0 ? formatPt(sum) : "", fontBold));
            taskSumCell.setPadding(4f);
            taskSumCell.setPaddingBottom(7f);
            taskSumCell.setBorderColor(GRID_COLOR);
            taskSumCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            taskSumCell.setBackgroundColor(HEADER_BG_COLOR);
            table.addCell(taskSumCell);
        }

        PdfPCell emptyNotesCell = new PdfPCell(new Phrase("", fontRegular));
        emptyNotesCell.setPadding(4f);
        emptyNotesCell.setPaddingBottom(7f);
        emptyNotesCell.setBorderColor(GRID_COLOR);
        emptyNotesCell.setBackgroundColor(HEADER_BG_COLOR);
        table.addCell(emptyNotesCell);

        PdfPCell emptyLocCell = new PdfPCell(new Phrase("", fontRegular));
        emptyLocCell.setPadding(4f);
        emptyLocCell.setPaddingBottom(7f);
        emptyLocCell.setBorderColor(GRID_COLOR);
        emptyLocCell.setBackgroundColor(HEADER_BG_COLOR);
        table.addCell(emptyLocCell);

        // Table Footer 2: Total PT row
        PdfPCell totalPtLabelCell = new PdfPCell(new Phrase("Gesamtzahl PT", fontBold));
        totalPtLabelCell.setPadding(4f);
        totalPtLabelCell.setPaddingBottom(7f);
        totalPtLabelCell.setColspan(2);
        totalPtLabelCell.setBorderColor(GRID_COLOR);
        totalPtLabelCell.setHorizontalAlignment(Element.ALIGN_LEFT);
        totalPtLabelCell.setBackgroundColor(HEADER_BG_COLOR);
        table.addCell(totalPtLabelCell);

        PdfPCell totalPtValCell = new PdfPCell(new Phrase(formatPt(totalPtSum), fontBold));
        totalPtValCell.setPadding(4f);
        totalPtValCell.setPaddingBottom(7f);
        totalPtValCell.setColspan(totalCols - 2);
        totalPtValCell.setBorderColor(GRID_COLOR);
        totalPtValCell.setHorizontalAlignment(Element.ALIGN_LEFT);
        totalPtValCell.setBackgroundColor(HEADER_BG_COLOR);
        table.addCell(totalPtValCell);

        document.add(table);

        // Optional project footer text
        if (projectConfig != null && projectConfig.getPdfFooterText() != null && !projectConfig.getPdfFooterText().isBlank()) {
            Paragraph footer = new Paragraph(projectConfig.getPdfFooterText(), fontRegular);
            footer.setSpacingBefore(15f);
            document.add(footer);
        }
    }

    private PdfPCell createHeaderCell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(4f);
        cell.setPaddingBottom(7f);
        cell.setHorizontalAlignment(alignment);
        cell.setBorderColor(GRID_COLOR);
        cell.setBackgroundColor(HEADER_BG_COLOR);
        return cell;
    }

    private PdfPCell createBodyCell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(4f);
        cell.setPaddingBottom(7f);
        cell.setHorizontalAlignment(alignment);
        cell.setBorderColor(GRID_COLOR);
        return cell;
    }

    private PdfPCell createNotesCell(List<String> items, Font font) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(4f);
        cell.setPaddingTop(2f);
        cell.setPaddingBottom(7f);
        cell.setBorderColor(GRID_COLOR);
        if (items == null || items.isEmpty()) {
            return cell;
        }

        org.openpdf.text.List list = new org.openpdf.text.List(false, 10f);
        list.setListSymbol(new Chunk("\u2022 ", font));
        for (String item : items) {
            ListItem listItem = new ListItem(item, font);
            listItem.setSpacingAfter(1.5f);
            list.add(listItem);
        }
        cell.addElement(list);
        return cell;
    }

    public static String formatPt(Double val) {
        if (val == null || val == 0.0) {
            return "0";
        }
        if (val == Math.floor(val)) {
            return String.format(Locale.US, "%.0f", val);
        }
        return BigDecimal.valueOf(val).stripTrailingZeros().toPlainString();
    }
}
