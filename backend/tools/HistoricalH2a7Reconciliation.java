package com.ffdl.webjudicial.historico.service;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import tools.jackson.databind.json.JsonMapper;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Conciliacion H2A.7 sobre captura actual; reutiliza el DRY-RUN H2A.6, sin aprobar mapeos. */
public class HistoricalH2a7Reconciliation {
    public static void main(String[]args){try{run(args);}catch(Exception e){System.err.println("H2A7_RECONCILIATION_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    static void run(String[]args)throws Exception {
        if(args.length!=4)throw new IllegalArgumentException();
        Path snapshotPath=Path.of(args[1]),out=Path.of(args[2]),privateDir=Path.of(args[3]);
        byte[] snapshotBytes=Files.readAllBytes(snapshotPath);var db=JsonMapper.builder().build().readTree(snapshotBytes);
        Instant captured=Instant.ofEpochSecond(db.path("capturedEpoch").asLong());
        if(!db.path("database").asString().equals("webjudicial")||!db.path("endpoint").asString().equals("127.0.0.1:5433")||!db.path("readOnly").asString().equals("on")||Duration.between(captured,Instant.now()).abs().compareTo(Duration.ofMinutes(5))>0)
            throw new IllegalArgumentException("Se requiere captura actual READ ONLY del destino autorizado");
        var entries=new TreeMap<String,Map<Integer,String>>();
        for(String kind:List.of("sucursales","juzgados","tipos_juicio","tipos_garantia","oficiales","estados")){var map=new TreeMap<Integer,String>();for(var v:db.path("catalogs").path(kind))if(map.putIfAbsent(v.path("id").asInt(),v.path("nombre").asString())!=null)throw new IllegalArgumentException();entries.put(kind,map);}
        var catalog=new CatalogSnapshot(hash(new String(snapshotBytes,StandardCharsets.UTF_8)),captured,true,entries);
        HistoricalH2a6Preview.run(args);
        var publicRows=read(out.resolve("catalogos-propuestas.csv"));var privateRows=read(privateDir.resolve("catalogos-originales-base64.csv"));
        var original=new TreeMap<String,String>();for(var r:privateRows)original.put(r.get(0),new String(Base64.getDecoder().decode(r.get(2)),StandardCharsets.UTF_8));
        String source=null;
        // La identidad de origen usada por las referencias es la huella del libro, no el sourceId de un caso.
        for(String line:Files.readAllLines(out.resolve("resumen.txt")))if(line.startsWith("SOURCE_SHA256="))source=line.substring("SOURCE_SHA256=".length());
        requireHash(source);
        var service=new HistoricalCatalogReconciler();var groups=new TreeMap<String,List<String>>();
        var counts=new EnumMap<HistoricalCatalogReconciler.Category,Integer>(HistoricalCatalogReconciler.Category.class);
        var results=new StringBuilder("proposal_ref,catalog,reference_digest,category,cause,lexical_group,raw_variants_in_group,existing_candidate_ids,confirmed_id,creation_authorized\n");
        var privateReadable=new StringBuilder("proposal_ref,catalog,source_value_for_private_review,original_utf8_base64\n");
        var inspected=new TreeMap<String,HistoricalCatalogReconciler.Result>();
        for(var row:publicRows){String ref=row.get(0),kind=row.get(1),value=original.get(ref);boolean formula=row.get(4).equals("SOURCE_FORMULA_REQUIRES_VERIFICATION");
            boolean nullable=nullable(db,kind);var result=service.reconcile(source,kind,value,formula?CellType.FORMULA:CellType.STRING,nullable,catalog,null);
            inspected.put(ref,result);groups.computeIfAbsent(result.canonicalDigest(),k->new ArrayList<>()).add(ref);counts.merge(result.category(),1,Integer::sum);
            privateReadable.append(ref).append(',').append(kind).append(',').append(csvSafe(value)).append(',').append(Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8))).append('\n');
        }
        for(var row:publicRows){var r=inspected.get(row.get(0));results.append(row.get(0)).append(',').append(row.get(1)).append(',').append(row.get(2)).append(',').append(r.category()).append(',').append(r.cause()).append(",LEX-").append(r.canonicalDigest().substring(0,16)).append(',').append(groups.get(r.canonicalDigest()).size()).append(',').append(r.databaseCandidates().stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append(',').append(r.confirmedId()==null?"":r.confirmedId()).append(",false\n");}
        HistoricalH2a6Preview.save(out,"conciliacion-45-propuestas.csv",results.toString());HistoricalH2a6Preview.save(privateDir,"catalogos-valores-privados.csv",privateReadable.toString());
        var aliases=new StringBuilder("lexical_group,catalog,raw_proposal_refs,variants,approval_state\n");
        var kindByRef=new TreeMap<String,String>();for(var r:publicRows)kindByRef.put(r.getFirst(),r.get(1));
        groups.forEach((digest,refs)->{if(refs.size()>1)aliases.append("LEX-").append(digest.substring(0,16)).append(',').append(kindByRef.get(refs.getFirst())).append(',').append(String.join("|",refs)).append(',').append(refs.size()).append(",LEXICAL_ALIAS_CANDIDATE_NOT_MERGED_OR_APPROVED\n");});
        HistoricalH2a6Preview.save(out,"alias-lexicos-pendientes.csv",aliases.toString());
        var inventory=new StringBuilder("catalog,existing_records,source_raw_proposals,source_literal_groups,source_formula_or_ambiguous,nullable_when_absent\n");
        for(String kind:List.of("juzgados","tipos_juicio","tipos_garantia","oficiales","estados")){
            var refs=publicRows.stream().filter(r->r.get(1).equals(kind)).map(List::getFirst).toList();
            long literalGroups=refs.stream().filter(r->inspected.get(r).category()==HistoricalCatalogReconciler.Category.C_NEW_CANDIDATE).map(r->inspected.get(r).canonicalDigest()).distinct().count();
            long ambiguous=refs.stream().filter(r->inspected.get(r).category()==HistoricalCatalogReconciler.Category.D_ABSENT_OR_AMBIGUOUS).count();
            inventory.append(kind).append(',').append(catalog.rows(kind).size()).append(',').append(refs.size()).append(',').append(literalGroups).append(',').append(ambiguous).append(',').append(nullable(db,kind)).append('\n');
        }
        HistoricalH2a6Preview.save(out,"catalogos-actuales-resumen.csv",inventory.toString());
        var domains=new StringBuilder("catalog,database_id,category,origin_assignment,approval_required\n");
        for(var e:catalog.rows("estados").entrySet())domains.append("estados,").append(e.getKey()).append(",B_EXISTING_REUSABLE,NOT_ASSIGNED_TO_ANY_CASE,true\n");
        for(var e:catalog.rows("sucursales").entrySet())domains.append("sucursales,").append(e.getKey()).append(",A_CONFIRMED,EXISTING_BRANCH_NAME_MATCH,false\n");
        HistoricalH2a6Preview.save(out,"dominios-existentes-reutilizables.csv",domains.toString());
        var marks=read(out.resolve("decisiones-pendientes.csv"));var markGroups=new TreeMap<String,List<List<String>>>();
        for(var m:marks)markGroups.computeIfAbsent(m.get(3)+"/"+m.get(5),k->new ArrayList<>()).add(m);
        var markSummary=new StringBuilder("decision,source_shape,case_count,summary_rows,proposed_rule,approved,applied\n");
        markGroups.forEach((key,rows)->{String[]k=key.split("/",2);String proposal=k[1].equals("MARK_X_NOT_APPROVED")?"CONFIRM_IF_X_MEANS_TRUE_FOR_THIS_FIELD":k[1].equals("BLANK")?"UNKNOWN_DO_NOT_DEFAULT_FALSE":k[1].equals("COLUMN_ABSENT")?"NO_SOURCE_REQUIRE_INDIVIDUAL_DECISION_OR_APPROVED_RULE":"MANUAL_REVIEW_NO_AUTOMATIC_VALUE";markSummary.append(k[0]).append(',').append(k[1]).append(',').append(rows.size()).append(',').append(rows.stream().map(r->r.get(1)).collect(java.util.stream.Collectors.joining("|"))).append(',').append(proposal).append(",false,false\n");});
        HistoricalH2a6Preview.save(out,"estados-marcas-propuestas.csv",markSummary.toString());
        sourceStateEvidence(Path.of(args[0]),out,db);
        long newGroups=inspected.values().stream().filter(r->r.category()==HistoricalCatalogReconciler.Category.C_NEW_CANDIDATE).map(HistoricalCatalogReconciler.Result::canonicalDigest).distinct().count();
        String summary="CONCILIATION_RULE="+HistoricalCatalogReconciler.RULE_VERSION+"\nELIGIBILITY_RULE=H2A.6-1\nDATABASE_CURRENT_VERIFIED=true\nDATABASE_CAPTURED_AT="+captured+"\nDATABASE_SNAPSHOT_SHA256="+catalog.originRef()+"\nRAW_PROPOSALS="+publicRows.size()+"\n";
        for(var category:HistoricalCatalogReconciler.Category.values())summary+=category+"="+counts.getOrDefault(category,0)+"\n";
        summary+="NEW_LITERAL_LEXICAL_GROUPS="+newGroups+"\nCREATED_DATABASE_RECORDS=0\nASSIGNED_NEW_IDS=0\nNO_BUSINESS_RULES_APPLIED=true\n";
        HistoricalH2a6Preview.save(out,"conciliacion-resumen.txt",summary);System.out.print(summary);
    }
    static void sourceStateEvidence(Path excel,Path out,tools.jackson.databind.JsonNode db)throws Exception {
        var reader=new HistoricalWorkbookReader();
        var evidence=new StringBuilder("sheet,row,source_id,state_column_present,state_nullable,state_proposal,demanda_shape,presentation_date_shape,demanda_proposal,cancelado_shape,transaccion_shape,approved,applied\n");
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(Files.readAllBytes(excel)))) {
            for(var m:read(out.resolve("matriz-expedientes.csv"))) {
                var sheet=wb.getSheetAt(Integer.parseInt(m.get(0))-1);var row=sheet.getRow(Integer.parseInt(m.get(1))-1);
                var header=reader.findHeader(sheet,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),sheet.getWorkbook().getSheetIndex(sheet));
                var columns=new TreeMap<String,Integer>();for(var cell:sheet.getRow(header.row()))columns.put(reader.normalize(reader.text(cell)),cell.getColumnIndex());
                String demand=shape(reader,row,columns,"demandapresentada");String date=shape(reader,row,columns,"fechadepresentaciondelademanda");
                Integer dateCol=columns.get("fechadepresentaciondelademanda");var dateCell=dateCol==null?null:row.getCell(dateCol);
                if(dateCell!=null&&!reader.blank(dateCell)&&dateCell.getCellType()!=CellType.FORMULA)date=reader.parseDate(dateCell,wb.isDate1904())==null?"INVALID_OR_AMBIGUOUS_DATE":"VALID_LITERAL_DATE";
                evidence.append(m.get(0)).append(',').append(m.get(1)).append(',').append(m.get(2)).append(',').append(columns.containsKey("estado")).append(',').append(nullable(db,"estados")).append(",NO_AUTOMATIC_STATE_REQUIRES_APPROVAL,").append(demand).append(',').append(date).append(",REVIEW_MARK_AND_DATE_WITHOUT_DEFAULT_TRUE,").append(shape(reader,row,columns,"cancelado")).append(',').append(shape(reader,row,columns,"transaccion")).append(",false,false\n");
            }
        }
        HistoricalH2a6Preview.save(out,"evidencia-estados-por-expediente.csv",evidence.toString());
    }
    static String shape(HistoricalWorkbookReader reader,org.apache.poi.ss.usermodel.Row row,Map<String,Integer> columns,String key){Integer col=columns.get(key);if(col==null)return "COLUMN_ABSENT";var cell=row.getCell(col);if(reader.blank(cell))return "BLANK_UNKNOWN";if(cell.getCellType()==CellType.FORMULA)return "FORMULA_NOT_EVALUATED";if(cell.getCellType()==CellType.BOOLEAN)return cell.getBooleanCellValue()?"EXPLICIT_TRUE":"EXPLICIT_FALSE";String value=reader.normalize(reader.text(cell));if(value.equals("x"))return "X_REQUIRES_APPROVAL";if(Set.of("si","true","v").contains(value))return "EXPLICIT_TRUE";if(Set.of("no","false","f").contains(value))return "EXPLICIT_FALSE";return "OTHER_LITERAL_REQUIRES_REVIEW";}
    static boolean nullable(tools.jackson.databind.JsonNode db,String kind){String column=switch(kind){case "juzgados"->"juzgado_id";case "tipos_juicio"->"tipo_juicio_id";case "tipos_garantia"->"tipo_garantia_id";case "oficiales"->"oficial_id";case "estados"->"estado_id";default->"";};for(var row:db.path("schema"))if(row.path("table").asString().equals("casos")&&row.path("column").asString().equals(column))return row.path("nullable").asString().equals("YES");return false;}
    static List<List<String>> read(Path file)throws Exception {var lines=Files.readAllLines(file);var rows=new ArrayList<List<String>>();for(String line:lines.subList(1,lines.size()))if(!line.isBlank())rows.add(List.of(line.split(",",-1)));return rows;}
    static String csvSafe(String value){String safe=value;if(!safe.isEmpty()&&"=+-@\t\r\n".indexOf(safe.charAt(0))>=0)safe="'"+safe;return "\""+safe.replace("\"","\"\"")+"\"";}
}
