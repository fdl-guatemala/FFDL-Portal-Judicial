package com.ffdl.webjudicial.historico.service;

import java.util.*;
import org.apache.poi.ss.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFeasibilityReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Inspeccion del resumen; nunca interpreta un nombre o saldo de caso como identidad/base individual verificada. */
public final class HistoricalFeasibilityPlanner {
    private final HistoricalWorkbookReader reader;
    public HistoricalFeasibilityPlanner(HistoricalWorkbookReader reader){this.reader=reader;}
    public CaseAssessment assess(String source,Location location,String caseKey,Row row,Map<String,Integer> columns,
            Set<String> duplicates,List<HistoricalBatchReport.Field> fields,boolean date1904) {
        Cell creditCell=cell(row,columns,"noasistenciafinanciera");
        String creditValue=reader.identifier(creditCell);
        OptionalValue credit;
        if(duplicates.contains("noasistenciafinanciera"))credit=new OptionalValue("REVIEW","DUPLICATE_CREDIT_HEADER",null,null);
        else if(reader.blank(creditCell))credit=new OptionalValue("ABSENT_NULL_ALLOWED","OPTIONAL_HISTORICAL_CREDIT_ABSENT",null,null);
        else if(creditValue.isEmpty()||creditValue.length()>50)credit=new OptionalValue("REVIEW","CREDIT_PRESENT_BUT_UNVERIFIABLE",null,null);
        else credit=new OptionalValue("PRESENT","OPTIONAL_CREDIT_PRESERVED",hash("historical-credit\0"+creditValue),creditValue);
        HistoricalDate historicalDate;
        Cell dateCell=cell(row,columns,"fechadeactualizacion");
        if(duplicates.contains("fechadeactualizacion"))historicalDate=new HistoricalDate("REVIEW","DUPLICATE_HISTORICAL_UPDATED_HEADER",null);
        else if(reader.blank(dateCell))historicalDate=new HistoricalDate("ABSENT_NULL_ALLOWED","OPTIONAL_HISTORICAL_UPDATED_ABSENT",null);
        else if(dateCell.getCellType()==CellType.FORMULA)historicalDate=new HistoricalDate("FORMULA_PRESERVED_NULL_ALLOWED","OPTIONAL_HISTORICAL_UPDATED_FORMULA_PRESERVED_NOT_EVALUATED",null,dateCell.getCellFormula());
        else {
            var date=reader.parseDate(dateCell,date1904);
            historicalDate=new HistoricalDate(date==null?"REVIEW":"PRESENT",date==null?"HISTORICAL_UPDATED_DATE_INVALID_OR_AMBIGUOUS":"HISTORICAL_UPDATED_LITERAL_PRESERVED",date);
        }
        var available=new ArrayList<String>();var problems=new ArrayList<String>();
        for(String target:List.of("capital","gastos_administrativos","mora","gastos_cobranza","edictos","costas_procesales")) {
            var field=fields.stream().filter(f->f.sourceId().equals(source)&&f.target().equals("demandados."+target)).findFirst();
            if(field.isPresent()&&field.get().valueDigest()!=null&&field.get().state()!=HistoricalBatchReport.FieldState.BLOCKED)available.add(target);
            else problems.add(target+":"+field.map(HistoricalBatchReport.Field::cause).orElse("SOURCE_FIELD_ABSENT"));
        }
        Cell names=cell(row,columns,"demandados");
        String membership=reader.blank(names)?"MEMBERSHIP_MISSING":names.getCellType()==CellType.FORMULA?"MEMBERSHIP_FORMULA_REQUIRES_REVIEW":"LITERAL_PARTY_SET_REQUIRES_MEMBERSHIP_CONFIRMATION";
        // Se desconocen cantidad y atribucion individual. No se llama al calculador con los importes del caso.
        var balance=new HistoricalIndividualBalance().assess(false,Map.of());
        return new CaseAssessment(source,location,caseKey,null,"POSTGRESQL_IDENTITY_AT_FUTURE_INSERT",credit,historicalDate,
                membership,null,"POSTGRESQL_IDENTITY_AFTER_MEMBER_CONFIRMATION","GROUP_MEMBERSHIP_AND_REQUIRED_GROUP_CODE_UNCONFIRMED",
                available,problems,balance.missing().stream().map(Enum::name).toList(),balance.calculable());
    }
    private Cell cell(Row row,Map<String,Integer> columns,String key){Integer n=columns.get(key);return n==null?null:row.getCell(n);}
}
