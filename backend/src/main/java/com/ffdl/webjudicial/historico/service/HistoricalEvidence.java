package com.ffdl.webjudicial.historico.service;

import java.util.*;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Evidencia sensible solo en memoria; no exportar ni registrar estas estructuras. */
final class HistoricalEvidence {
    static final Pattern REFERENCE=Pattern.compile("^(?:'((?:[^']|'')+)'|([\\p{L}\\p{N}_ .-]+))!\\$?([A-Z]{1,3})\\$?([1-9][0-9]{0,6})$");
    record Fields(Map<String,String> values,Set<String> invalid,Map<String,Integer> columns) {
        String get(String key){return values.getOrDefault(key,"");}
        @Override public String toString(){return "Fields[redacted]";}
    }
    private final HistoricalWorkbookReader reader;
    HistoricalEvidence(HistoricalWorkbookReader reader){this.reader=reader;}
    Fields summary(Row row,Row header) {
        var values=new HashMap<String,String>();var invalid=new HashSet<String>();var cols=new HashMap<String,Integer>();
        for(Cell label:header)put(row,label,values,invalid,cols);
        return new Fields(values,invalid,cols);
    }
    Fields ficha(Sheet sheet) {
        var values=new HashMap<String,String>();var invalid=new HashSet<String>();var cols=new HashMap<String,Integer>();
        for(int r=0;r<Math.min(4,sheet.getLastRowNum());r++) {
            Row row=sheet.getRow(r+1),header=sheet.getRow(r);if(row==null||header==null)continue;
            for(Cell label:header)put(row,label,values,invalid,cols);
        }
        return new Fields(values,invalid,cols);
    }
    private void put(Row row,Cell label,Map<String,String> values,Set<String> invalid,Map<String,Integer> cols) {
        String key=field(reader.text(label));if(key==null)return;
        Cell cell=row.getCell(label.getColumnIndex());String value=reader.identifier(cell);
        if(key.equals("CORRELATIVO")&&positive(value)==null&&!value.isBlank())invalid.add(key);
        if(key.equals("CORRELATIVO")&&positive(value)!=null)value=positive(value).toString();
        if(!reader.blank(cell)&&value.isEmpty())invalid.add(key);
        String old=values.putIfAbsent(key,value);if(old!=null&&!old.equals(value))invalid.add(key);
        cols.putIfAbsent(key,label.getColumnIndex());
    }
    String field(String text) {
        return switch(reader.normalize(text)) {
            case "sucursal"->"BRANCH";case "correlativo","correlativofisico"->"CORRELATIVO";
            case "nodeexpediente","noexpediente"->"EXPEDIENTE";case "nodeproceso","noproceso"->"PROCESO";default->null;
        };
    }
    static Integer positive(String value) {
        try {if(!value.matches("[0-9]+"))return null;int n=Integer.parseInt(value);return n>0?n:null;}
        catch(NumberFormatException e){return null;}
    }
    Cell cell(XSSFWorkbook wb,int sheet,int row,int column) {
        Row r=wb.getSheetAt(sheet).getRow(row);return r==null?null:r.getCell(column);
    }
}
