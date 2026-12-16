package com.foodspot.invoice;

import com.foodspot.model.Order;
import com.foodspot.model.OrderItemSnapshot;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
public class PdfInvoiceGenerator {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a").withZone(ZoneId.of("Asia/Kolkata"));

    public byte[] generateInvoicePdf(Order order) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, new Color(200, 50, 40));
            Font headingFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 10);
            Font smallFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);

            Paragraph header = new Paragraph("FoodSpot — Tax Invoice", brandFont);
            header.setSpacingAfter(6f);
            doc.add(header);

            doc.add(new Paragraph("Invoice No: " + safe(order.getInvoiceNumber()), headingFont));
            doc.add(new Paragraph("Order No: " + safe(order.getOrderNumber()), bodyFont));
            doc.add(new Paragraph("Order Date: " + DATE_FORMATTER.format(Instant.ofEpochMilli(order.getCreatedAt())), bodyFont));
            doc.add(new Paragraph("Order Type: " + (order.getOrderType() != null ? order.getOrderType().name() : ""), bodyFont));
            doc.add(new Paragraph(" "));

            PdfPTable meta = new PdfPTable(2);
            meta.setWidthPercentage(100);
            meta.setSpacingAfter(12f);

            PdfPCell restCell = new PdfPCell();
            restCell.setPadding(8f);
            restCell.addElement(new Paragraph("Restaurant", headingFont));
            restCell.addElement(new Paragraph(safe(order.getRestaurantName()), bodyFont));
            restCell.addElement(new Paragraph(safe(order.getRestaurantAddress()), smallFont));
            restCell.addElement(new Paragraph("Phone: " + safe(order.getRestaurantPhone()), smallFont));
            meta.addCell(restCell);

            PdfPCell custCell = new PdfPCell();
            custCell.setPadding(8f);
            custCell.addElement(new Paragraph("Billed To", headingFont));
            custCell.addElement(new Paragraph(safe(order.getCustomerName()), bodyFont));
            custCell.addElement(new Paragraph(safe(order.getCustomerEmail()), smallFont));
            custCell.addElement(new Paragraph("Phone: " + safe(order.getCustomerPhone()), smallFont));
            if (order.getAddressSnapshot() != null) {
                custCell.addElement(new Paragraph(safe(order.getAddressSnapshot().getAddressLine()) + ", "
                        + safe(order.getAddressSnapshot().getCity()), smallFont));
            } else if (order.getTableReference() != null) {
                custCell.addElement(new Paragraph("Table: " + order.getTableReference(), smallFont));
            }
            meta.addCell(custCell);
            doc.add(meta);

            PdfPTable itemsTable = new PdfPTable(new float[]{4.5f, 1f, 1.5f, 1.5f});
            itemsTable.setWidthPercentage(100);
            itemsTable.setSpacingAfter(12f);
            addHeaderCell(itemsTable, "Item & Customizations", headingFont);
            addHeaderCell(itemsTable, "Qty", headingFont);
            addHeaderCell(itemsTable, "Unit Price", headingFont);
            addHeaderCell(itemsTable, "Total", headingFont);

            for (OrderItemSnapshot item : order.getItemsSnapshot()) {
                StringBuilder details = new StringBuilder(safe(item.getItemName()));
                if (!item.getCustomizationsSummary().isEmpty()) {
                    details.append("\n  Options: ").append(String.join(", ", item.getCustomizationsSummary()));
                }
                if (!item.getAddOnsSummary().isEmpty()) {
                    details.append("\n  Add-ons: ").append(String.join(", ", item.getAddOnsSummary()));
                }
                if (item.getSpiceLevel() != null && !item.getSpiceLevel().isBlank()) {
                    details.append("\n  Spice: ").append(item.getSpiceLevel());
                }
                if (item.getInstructions() != null && !item.getInstructions().isBlank()) {
                    details.append("\n  Note: ").append(item.getInstructions());
                }
                itemsTable.addCell(new PdfPCell(new Phrase(details.toString(), bodyFont)));
                itemsTable.addCell(new PdfPCell(new Phrase(String.valueOf(item.getQuantity()), bodyFont)));
                itemsTable.addCell(new PdfPCell(new Phrase(money(item.getEffectiveUnitPrice()), bodyFont)));
                itemsTable.addCell(new PdfPCell(new Phrase(money(item.getLineTotal()), bodyFont)));
            }
            doc.add(itemsTable);

            PdfPTable totals = new PdfPTable(2);
            totals.setWidthPercentage(50);
            totals.setHorizontalAlignment(Element.ALIGN_RIGHT);
            addTotalRow(totals, "Subtotal", money(order.getSubtotal()), bodyFont);
            addTotalRow(totals, "Discount" + (order.getCouponCode() != null ? " (" + order.getCouponCode() + ")" : ""),
                    "-" + money(order.getDiscount()), bodyFont);
            addTotalRow(totals, "Tax", money(order.getTax()), bodyFont);
            addTotalRow(totals, "Packaging Fee", money(order.getPackagingFee()), bodyFont);
            addTotalRow(totals, "Delivery Fee", money(order.getDeliveryFee()), bodyFont);
            addTotalRow(totals, "Final Total", money(order.getTotal()), headingFont);
            doc.add(totals);

            doc.add(new Paragraph(" "));
            doc.add(new Paragraph("Payment Method: " + (order.getPaymentMethod() != null ? order.getPaymentMethod().name() : ""), bodyFont));
            doc.add(new Paragraph("Payment Status: " + (order.getPaymentStatus() != null ? order.getPaymentStatus().name() : ""), bodyFont));
            doc.add(new Paragraph("\nThank you for ordering with FoodSpot!", smallFont));

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate invoice PDF", ex);
        }
    }

    private void addHeaderCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(new Color(245, 240, 238));
        cell.setPadding(6f);
        table.addCell(cell);
    }

    private void addTotalRow(PdfPTable table, String label, String value, Font font) {
        PdfPCell l = new PdfPCell(new Phrase(label, font));
        l.setPadding(4f);
        PdfPCell v = new PdfPCell(new Phrase(value, font));
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        v.setPadding(4f);
        table.addCell(l);
        table.addCell(v);
    }

    private String money(double val) {
        return String.format(Locale.US, "INR %.2f", val);
    }

    private String safe(String val) {
        return val != null ? val : "";
    }
}
