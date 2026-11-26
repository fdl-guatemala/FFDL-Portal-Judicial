package com.ffdl.webjudicial.historico.service;

import java.util.*;
import java.util.regex.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.util.CellReference;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Separadores confirmados por negocio: coma y conjuncion y. No vincula casos por nombre. */
public final class HistoricalPartyReader {
    private static final Pattern REF=Pattern.compile("^(?:'((?:[^']|'')+)'|([\\p{L}\\p{N}_ .-]+))!\\$?([A-Z]{1,3})\\$?([1-9][0-9]{0,6})$");
    private final HistoricalWorkbookReader reader;
    public HistoricalPartyReader(HistoricalWorkbookReader reader){this.reader=reader;}
    public Parties read(XSSFWorkbook wb,Cell cell,String source,Location location,HistoricalActionReport actions,boolean duplicate) {
        if(duplicate)return pending("DUPLICATE_PARTY_HEADER",location,null);
        if(reader.blank(cell))return pending("MEMBERSHIP_MISSING",location,null);
        Location evidence=location;
        if(cell.getCellType()==CellType.FORMULA) {
            var m=REF.matcher(cell.getCellFormula());
            if(!m.matches())return pending("PARTY_FORMULA_UNSUPPORTED",location,null);
            String name=m.group(1)==null?m.group(2):m.group(1).replace("''", "'");int index=wb.getSheetIndex(name);
            if(index<0||actions.sheets().stream().noneMatch(s->s.location().sheet()==index+1&&source.equals(s.caseSourceId())))return pending("PARTY_FORMULA_TARGET_NOT_VERIFIED_FOR_CASE",location,null);
            int r=Integer.parseInt(m.group(4))-1,c=CellReference.convertColStringToIndex(m.group(3));
            if(c>16383||r>10000)return pending("PARTY_FORMULA_TARGET_OUT_OF_BOUNDS",location,null);
            Row row=wb.getSheetAt(index).getRow(r);cell=row==null?null:row.getCell(c);evidence=new Location(index+1,r+1);
        }
        if(cell==null||cell.getCellType()!=CellType.STRING)return pending("PARTY_LITERAL_REQUIRED",evidence,null);
        String literal=cell.getStringCellValue().strip();String digest=hash("H2A5-parties\0"+source+"\0"+literal);
        if(literal.isBlank()||literal.length()>20000||literal.matches("(?is).*(?:\\betc\\.?|\\botros\\b|\\bintegrantes\\b|\\bgrupo\\b|\\.\\.\\.).*"))return pending("PARTY_LIST_INCOMPLETE_OR_GROUP_LABEL",evidence,digest);
        String[] parts=literal.split("(?iu)\\s+y\\s+|,",-1);var members=new ArrayList<Member>();var seen=new HashSet<String>();
        for(int i=0;i<parts.length;i++) {
            String value=parts[i].strip();
            if(value.isBlank()||value.length()>150||!value.matches("[\\p{L}\\p{M} .’'\\-]+")||!seen.add(reader.normalize(value)))return pending("PARTY_LIST_AMBIGUOUS_OR_DUPLICATED",evidence,digest);
            members.add(new Member(hash("H2A5-member\0"+source+"\0"+(i+1)),i+1,value));
        }
        return new Parties("CONFIRMED","BUSINESS_CONFIRMED_LITERAL_DELIMITERS",digest,evidence,members,members.size());
    }
    private Parties pending(String cause,Location location,String digest){return new Parties("REVIEW",cause,digest,location,List.of(),null);}
}
