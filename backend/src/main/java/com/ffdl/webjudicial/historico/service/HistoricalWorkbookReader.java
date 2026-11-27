package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalReport;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import static com.ffdl.webjudicial.historico.dto.HistoricalReport.Severity.*;

/** H1: sin entidades, repositorios, evaluadores de fórmulas, logs ni operaciones de escritura. */
public final class HistoricalWorkbookReader {
    public static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final Pattern REFERENCE = Pattern.compile("^(?:'((?:[^']|'')+)'|([\\p{L}\\p{N}_ .-]+))!\\$?([A-Z]{1,3})\\$?([1-9][0-9]{0,6})$");
    record Header(int row, Map<String,Integer> columns) {}
    private record Summary(int row, Map<String,String> identifiers, Set<Integer> targets) {}
    private static final Map<String,String> LABELS = Map.ofEntries(
            Map.entry("correlativofisico", "correlativo"), Map.entry("correlativo", "correlativo"),
            Map.entry("sucursal", "branch"), Map.entry("nodeexpediente", "expediente"), Map.entry("noexpediente", "expediente"),
            Map.entry("nodeproceso", "proceso"), Map.entry("noproceso", "proceso"),
            Map.entry("ultimagestion", "latest"), Map.entry("fechadeactualizacion", "updated"),
            Map.entry("fecha", "date"), Map.entry("gestiones", "description"), Map.entry("descripcion", "description"),
            Map.entry("accionesrealizadas", "description"));

    public HistoricalReport read(byte[] bytes, String sourceNamespace) {
        if (sourceNamespace == null || sourceNamespace.isBlank()) throw new IllegalArgumentException("Origen estable requerido");
        String snapshot = hash(bytes);
        if (bytes.length == 0 || bytes.length > MAX_BYTES || !boundedZip(bytes))
            return failure(snapshot, "FILE_INVALID_OR_LIMIT_EXCEEDED");
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            return read(workbook, sourceNamespace, snapshot);
        } catch (Exception e) { return failure(snapshot, "CORRUPT_OR_UNSUPPORTED_WORKBOOK"); }
    }

    HistoricalReport read(XSSFWorkbook workbook, String sourceNamespace, String snapshot) {
        var issues = new ArrayList<Issue>();
        var cases = new ArrayList<HistoricalReport.Case>();
        var actions = new ArrayList<Action>();
        if (workbook.getNumberOfSheets() > 200) return failure(snapshot, "TOO_MANY_SHEETS");
        for (var sheet : workbook) if (sheet.getLastRowNum() > 10000) return failure(snapshot, "TOO_MANY_ROWS");
        if (workbook.isMacroEnabled()) issue(issues, 0, 0, WARNING, "MACROS_NOT_EXECUTED");
        var summaries = new HashMap<Integer,Header>();
        var fichas = new HashMap<Integer,Header>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            var sheet = workbook.getSheetAt(i);
            var summary = findHeader(sheet, Set.of("correlativo", "expediente", "branch", "latest"), issues, i);
            var ficha = findHeader(sheet, Set.of("date", "description"), issues, i);
            if (summary != null) summaries.put(i, summary);
            if (ficha != null) fichas.put(i, ficha);
            if (summary == null && ficha == null) issue(issues, i+1, 1, WARNING, "UNRECOGNIZED_SHEET");
        }
        if (summaries.size() != 1) return failure(snapshot, "SUMMARY_MISSING_OR_AMBIGUOUS");
        int summaryIndex = summaries.keySet().iterator().next();
        fichas.remove(summaryIndex);
        Header header = summaries.get(summaryIndex);
        var sheet = workbook.getSheetAt(summaryIndex);
        var rows = new ArrayList<Summary>();
        for (int r = header.row()+1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || empty(row)) continue;
            var identifiers = identifiers(row, header, issues, summaryIndex);
            boolean evidence = identifiers.values().stream().anyMatch(v -> !v.isBlank());
            for (String key : List.of("latest", "updated")) {
                Integer col=header.columns().get(key);
                if(col!=null&&!blank(row.getCell(col)))evidence=true;
            }
            if (!evidence) { issue(issues,summaryIndex+1,r+1,WARNING,"SUMMARY_ROW_WITHOUT_CASE_EVIDENCE");continue; }
            Set<Integer> targets = new HashSet<>();
            for (String key : List.of("latest", "updated")) {
                Integer col = header.columns().get(key);
                Cell cell = col == null ? null : row.getCell(col);
                if (cell == null || cell.getCellType() != CellType.FORMULA) continue;
                var matcher = REFERENCE.matcher(cell.getCellFormula());
                if (!matcher.matches()) { issue(issues, summaryIndex+1, r+1, ERROR, "REFERENCE_UNSUPPORTED"); continue; }
                String name = matcher.group(1) == null ? matcher.group(2) : matcher.group(1).replace("''", "'");
                int target = workbook.getSheetIndex(name);
                int targetRow = Integer.parseInt(matcher.group(4))-1;
                int targetColumn = org.apache.poi.ss.util.CellReference.convertColStringToIndex(matcher.group(3));
                if (target < 0 || !fichas.containsKey(target) || targetRow > workbook.getSheetAt(target).getLastRowNum()
                        || targetColumn > 16383) issue(issues, summaryIndex+1, r+1, ERROR, "REFERENCE_TARGET_INVALID");
                else {
                    Row referencedRow=workbook.getSheetAt(target).getRow(targetRow);
                    if(referencedRow==null||blank(referencedRow.getCell(targetColumn)))
                        issue(issues,summaryIndex+1,r+1,ERROR,"REFERENCE_TARGET_EMPTY");
                    else targets.add(target);
                }
            }
            rows.add(new Summary(r, identifiers, targets));
        }
        Set<Integer> duplicates = new HashSet<>();
        for (String key : List.of("correlativo", "expediente")) {
            var seen = new HashMap<String,List<Integer>>();
            for (var row : rows) {
                String branch = row.identifiers().getOrDefault("branch", ""), id = row.identifiers().getOrDefault(key, "");
                if (!id.isBlank()) seen.computeIfAbsent(branch+"\u0000"+id, k -> new ArrayList<>()).add(row.row());
            }
            seen.values().stream().filter(v -> v.size()>1).forEach(duplicates::addAll);
        }
        var owners = new HashMap<Integer,List<Integer>>();
        for (var row : rows) for (int target : row.targets()) owners.computeIfAbsent(target, k -> new ArrayList<>()).add(row.row());
        Set<Integer> linked = new HashSet<>();
        for (var row : rows) {
            String caseId = origin(sourceNamespace, workbook, summaryIndex, row.row());
            Integer target = row.targets().size() == 1 ? row.targets().iterator().next() : null;
            if (duplicates.contains(row.row())) { issue(issues, summaryIndex+1, row.row()+1, ERROR, "DUPLICATE_CASE"); target = null; }
            if (target != null && owners.get(target).size() > 1) { issue(issues, summaryIndex+1, row.row()+1, ERROR, "MULTIPLE_CASES_FOR_SHEET"); target = null; }
            if (row.targets().size() > 1) issue(issues, summaryIndex+1, row.row()+1, ERROR, "CONFLICTING_REFERENCES");
            // Una referencia defectuosa no se compensa con otra aparentemente válida.
            final int excelRow = row.row()+1;
            if (issues.stream().anyMatch(i -> i.location().sheet()==summaryIndex+1 && i.location().row()==excelRow && i.severity()==ERROR)) target=null;
            if (target != null && !consistent(workbook.getSheetAt(target), row.identifiers(), issues, target)) target=null;
            if (target != null && row.identifiers().getOrDefault("proceso", "").isBlank()) {
                Sheet ficha = workbook.getSheetAt(target);
                for (int r=0;r<Math.min(4,ficha.getLastRowNum());r++) {
                    Row labels=ficha.getRow(r), values=ficha.getRow(r+1);
                    if(labels==null||values==null)continue;
                    for(Cell label:labels) if("proceso".equals(LABELS.get(normalize(text(label)))))
                        row.identifiers().put("proceso",identifier(values.getCell(label.getColumnIndex())));
                }
            }
            if (row.identifiers().getOrDefault("branch", "").isBlank() || row.identifiers().getOrDefault("correlativo", "").isBlank())
                issue(issues, summaryIndex+1, row.row()+1, WARNING, "DATABASE_IDENTITY_UNRESOLVED");
            if (target == null) issue(issues, summaryIndex+1, row.row()+1, WARNING, "CASE_WITHOUT_VERIFIED_SHEET");
            cases.add(new HistoricalReport.Case(caseId, new Location(summaryIndex+1,row.row()+1), row.identifiers().getOrDefault("branch", ""),
                    row.identifiers().getOrDefault("correlativo", ""), row.identifiers().getOrDefault("expediente", ""),
                    row.identifiers().getOrDefault("proceso", ""), target == null ? null : target+1));
            if (target != null) { linked.add(target); readActions(workbook, target, fichas.get(target), sourceNamespace, caseId, actions, issues); }
        }
        for (int target : new TreeSet<>(fichas.keySet())) if (!linked.contains(target)) {
            issue(issues, target+1, fichas.get(target).row()+1, WARNING, "ORPHAN_OR_UNRESOLVED_SHEET");
            readActions(workbook, target, fichas.get(target), sourceNamespace, null, actions, issues);
        }
        return new HistoricalReport(snapshot, cases, actions, issues);
    }
    private boolean consistent(Sheet sheet, Map<String,String> expected, List<Issue> issues, int index) {
        boolean ok=true;
        for (int r=0; r<Math.min(4,sheet.getLastRowNum()); r++) {
            Row labels=sheet.getRow(r), values=sheet.getRow(r+1); if(labels==null || values==null) continue;
            for (Cell label:labels) {
                String key=LABELS.get(normalize(text(label)));
                if (!Set.of("proceso","expediente","correlativo","branch").contains(key == null ? "" : key)) continue;
                Cell idCell=values.getCell(label.getColumnIndex());
                String value=identifier(idCell);
                if(!blank(idCell)&&value.isEmpty()){issue(issues,index+1,r+2,ERROR,"IDENTIFIER_UNVERIFIABLE");ok=false;}
                String wanted=expected.getOrDefault(key, "");
                if (!wanted.isEmpty() && !value.isEmpty() && !wanted.equals(value)) { issue(issues,index+1,r+2,ERROR,"IDENTIFIER_CONFLICT");ok=false; }
            }
        }
        return ok;
    }
    private void readActions(XSSFWorkbook wb,int index,Header header,String namespace,String caseId,List<Action> actions,List<Issue> issues) {
        Sheet sheet=wb.getSheetAt(index);
        for(int r=header.row()+1;r<=sheet.getLastRowNum();r++) {
            Row row=sheet.getRow(r);if(row==null)continue;
            Cell date=row.getCell(header.columns().get("date")), description=row.getCell(header.columns().get("description"));
            if(blank(date)&&blank(description))continue; // Ignora la numeración/formulas en columna A de filas vacías.
            if((date!=null&&date.getCellType()==CellType.FORMULA)||(description!=null&&description.getCellType()==CellType.FORMULA)) { issue(issues,index+1,r+1,ERROR,"ACTION_FORMULA_NOT_EVALUATED");continue; }
            LocalDate parsed=parseDate(date,wb.isDate1904());String content=text(description);
            if(parsed==null)issue(issues,index+1,r+1,ERROR,blank(date)?"DATE_MISSING":ambiguousDate(text(date))?"DATE_AMBIGUOUS":"DATE_INVALID");
            if(content.isBlank())issue(issues,index+1,r+1,ERROR,"DESCRIPTION_MISSING_OR_INVALID");
            if(caseId==null)issue(issues,index+1,r+1,WARNING,"ACTION_ASSOCIATION_UNRESOLVED");
            if(parsed!=null&&!content.isBlank()&&caseId!=null) {
                String source=origin(namespace,wb,index,r);
                actions.add(new Action(source,hash((parsed+"\u0000"+content).getBytes(StandardCharsets.UTF_8)),caseId,new Location(index+1,r+1),parsed,content));
            }
        }
        issue(issues,index+1,header.row()+1,WARNING,"AUTHOR_AND_ACTION_SCOPE_UNRESOLVED");
    }
    private boolean ambiguousDate(String value) {
        if (!value.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) return false;
        String[] p=value.split("/");int a=Integer.parseInt(p[0]),b=Integer.parseInt(p[1]);
        return a>=1&&a<=12&&b>=1&&b<=12&&a!=b;
    }
    LocalDate parseDate(Cell cell,boolean date1904) {
        try {
            if(cell==null)return null;
            if(cell.getCellType()==CellType.NUMERIC) {
                return excelDate(cell.getNumericCellValue(), DateUtil.isCellDateFormatted(cell), date1904);
            }
            return literalDate(text(cell));
        }catch(java.time.DateTimeException|NumberFormatException e){return null;}
    }
    static LocalDate excelDate(double serial, boolean dateFormat, boolean date1904) {
        if (!dateFormat || !DateUtil.isValidExcelDate(serial) || serial != Math.floor(serial) || (!date1904 && serial == 60))
            return null;
        return DateUtil.getLocalDateTime(serial, date1904).toLocalDate();
    }
    static LocalDate literalDate(String s) {
        try {
            if(s.matches("\\d{4}-\\d{2}-\\d{2}")&&!s.startsWith("0000"))return LocalDate.parse(s);
            if(!s.matches("\\d{1,2}/\\d{1,2}/\\d{4}"))return null;
            String[] parts=s.split("/");int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[1]),y=Integer.parseInt(parts[2]);
            if(y==0||(a<=12&&b<=12&&a!=b))return null;
            return LocalDate.of(y,a>12?b:a,a>12?a:b);
        }catch(java.time.DateTimeException|NumberFormatException e){return null;}
    }
    private Map<String,String> identifiers(Row row,Header header,List<Issue> issues,int sheet) {
        var result=new HashMap<String,String>();
        for(String key:List.of("correlativo","branch","expediente","proceso")) {
            Integer col=header.columns().get(key);if(col==null)continue;
            Cell cell=row.getCell(col);String id=identifier(cell);result.put(key,id);
            if(!blank(cell)&&id.isEmpty())issue(issues,sheet+1,row.getRowNum()+1,ERROR,"IDENTIFIER_TYPE_AMBIGUOUS");
        }
        return result;
    }
    String identifier(Cell cell) {
        if(cell==null)return "";
        if(cell.getCellType()==CellType.STRING)return cell.getStringCellValue().strip();
        if(cell.getCellType()==CellType.NUMERIC&&!DateUtil.isCellDateFormatted(cell)) {
            try {
                if(!Set.of("General","0").contains(cell.getCellStyle().getDataFormatString()))return "";
                var n=new BigDecimal(((org.apache.poi.xssf.usermodel.XSSFCell)cell).getRawValue()).toBigIntegerExact();
                return n.signum()>=0&&n.toString().length()<=15?n.toString():"";
            }catch(ArithmeticException|NumberFormatException e){return "";}
        }
        return "";
    }
    Header findHeader(Sheet sheet,Set<String> required,List<Issue> issues,int index) {
        Header found=null;
        for(int r=0;r<=Math.min(20,sheet.getLastRowNum());r++) {
            Row row=sheet.getRow(r);if(row==null)continue;
            var columns=new HashMap<String,Integer>();boolean duplicate=false;
            for(Cell cell:row) {String key=LABELS.get(normalize(text(cell)));if(key!=null&&columns.putIfAbsent(key,cell.getColumnIndex())!=null)duplicate=true;}
            if(columns.keySet().containsAll(required)) {
                if(duplicate||found!=null){issue(issues,index+1,r+1,ERROR,"HEADER_AMBIGUOUS");return null;}
                found=new Header(r,columns);
            }
        }
        return found;
    }
    private boolean empty(Row row){for(Cell c:row)if(!blank(c))return false;return true;}
    boolean blank(Cell cell){return cell==null||cell.getCellType()==CellType.BLANK||(cell.getCellType()==CellType.STRING&&cell.getStringCellValue().isBlank());}
    String text(Cell cell){return cell!=null&&cell.getCellType()==CellType.STRING?cell.getStringCellValue().strip():"";}
    String normalize(String text){return Normalizer.normalize(text,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");}
    String origin(String namespace,XSSFWorkbook wb,int sheet,int row){return hash((namespace+"\u0000"+wb.getCTWorkbook().getSheets().getSheetArray(sheet).getSheetId()+"\u0000"+(row+1)).getBytes(StandardCharsets.UTF_8));}
    private void issue(List<Issue> issues,int sheet,int row,Severity severity,String code){issues.add(new Issue(new Location(sheet,row),severity,code));}
    private HistoricalReport failure(String snapshot,String code){return new HistoricalReport(snapshot,List.of(),List.of(),List.of(new Issue(new Location(0,0),ERROR,code)));}
    String hash(byte[] value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));}catch(Exception e){throw new IllegalStateException("SHA-256 no disponible");}}
    private boolean boundedZip(byte[] bytes) {
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int count=0;long expanded=0;byte[] buffer=new byte[8192];var names=new HashSet<String>();java.util.zip.ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){if(++count>5000||!names.add(entry.getName()))return false;int read;while((read=zip.read(buffer))!=-1){expanded+=read;if(expanded>100L*1024*1024)return false;}}
            return count>0;
        }catch(IOException e){return false;}
    }
}
