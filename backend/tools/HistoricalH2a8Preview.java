package com.ffdl.webjudicial.historico.service;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** H2A.8: aplica reglas aprobadas solo en memoria; originales sensibles solo fuera del repo. */
public class HistoricalH2a8Preview {
    public static void main(String[]args){try{run(args);}catch(Exception e){System.err.println("H2A8_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    static void run(String[]args)throws Exception {
        if(args.length!=4)throw new IllegalArgumentException();
        Path excel=Path.of(args[0]),out=Path.of(args[2]),privateDir=Path.of(args[3]);
        byte[] original=Files.readAllBytes(excel),snapshot=Files.readAllBytes(Path.of(args[1]));
        var db=tools.jackson.databind.json.JsonMapper.builder().build().readTree(snapshot);
        if(!db.path("database").asString().equals("webjudicial")||!db.path("endpoint").asString().equals("127.0.0.1:5433")||!db.path("readOnly").asString().equals("on")||Duration.between(Instant.ofEpochSecond(db.path("capturedEpoch").asLong()),Instant.now()).abs().compareTo(Duration.ofMinutes(5))>0)throw new IllegalArgumentException();
        HistoricalH2a6Preview.run(args);
        var reader=new HistoricalWorkbookReader();var rules=new HistoricalApprovedRules();
        var entries=new TreeMap<String,Map<Integer,String>>();for(String kind:List.of("sucursales","juzgados","tipos_juicio","tipos_garantia","oficiales","estados")){var map=new TreeMap<Integer,String>();for(var e:db.path("catalogs").path(kind))map.put(e.path("id").asInt(),e.path("nombre").asString());entries.put(kind,map);}
        var catalog=new CatalogSnapshot(hash(new String(snapshot,StandardCharsets.UTF_8)),Instant.ofEpochSecond(db.path("capturedEpoch").asLong()),true,entries);
        var proposals=HistoricalH2a7Reconciliation.read(out.resolve("catalogos-propuestas.csv"));
        var proposalByDigest=new TreeMap<String,String>();for(var p:proposals)proposalByDigest.put(p.get(2),p.get(0));
        var publicCatalog=new StringBuilder("proposal_ref,catalog,sheet,row,cell,source_id,original_digest,normalized_digest,category,existing_ids,new_candidate,decision\n");
        var privateCatalog=new StringBuilder("proposal_ref,catalog,sheet,row,cell,original_value,normalized_value,formula_original_base64\n");
        var matrix=new StringBuilder("sheet,row,source_id,sucursal,correlativo_anonimo,eligibility,source,identity,financial,judicial_state,marks,catalogs,actions,persistence,parties,individual_totals,linked_actions,demanda_presentada,presentation_date_state,presentation_date_digest,cancelado,transaccion,source_issues,persistence_issues\n");
        var states=new StringBuilder("sheet,row,source_id,state_class,explicit_state_column,latest_action_source_ids,latest_action_candidates,earlier_actions_not_used_as_current_state,proposed_state_id,decision\n");
        var pending=new StringBuilder("sheet,row,source_id,cause\n");
        var marks=new StringBuilder("sheet,row,cell,source_id,field,value,cause,original_type,original_digest,import_value,import_cause\n");
        var originals=new TreeMap<String,String>();var kinds=new TreeMap<String,String>();var reconciler=new HistoricalCatalogReconciler();
        var links=HistoricalH2a7Reconciliation.read(out.resolve("actuaciones-por-caso.csv"));var ids=new TreeMap<String,List<String>>();
        for(var a:links)if(a.get(1).equals("ACTION")&&a.get(8).equals("ASSOCIATED"))ids.computeIfAbsent(a.get(5),k->new ArrayList<>()).add(a.get(4));
        var raw=reader.read(original,"abogado-ejemplo-h1");var rawActions=new TreeMap<String,com.ffdl.webjudicial.historico.dto.HistoricalReport.Action>();raw.actions().forEach(a->rawActions.put(a.sourceId(),a));
        int demands=0,dateCount=0,cancelTrue=0,cancelNull=0,transNull=0;int actionMatches=0;
        try(var wb=new XSSFWorkbook(new java.io.ByteArrayInputStream(original))) {
            for(var m:HistoricalH2a7Reconciliation.read(out.resolve("matriz-expedientes.csv"))) {
                int sheetIndex=Integer.parseInt(m.get(0))-1,rowIndex=Integer.parseInt(m.get(1))-1;var sheet=wb.getSheetAt(sheetIndex);var row=sheet.getRow(rowIndex);
                var header=reader.findHeader(sheet,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),sheetIndex);
                var cols=new TreeMap<String,Integer>();var duplicate=new HashSet<String>();for(var c:sheet.getRow(header.row())){String key=reader.normalize(reader.text(c));if(cols.putIfAbsent(key,c.getColumnIndex())!=null)duplicate.add(key);}
                var presentation=rules.presentation(cell(row,cols,"demandapresentada"),cols.get("demandapresentada"),
                        duplicate.contains("demandapresentada"),cell(row,cols,"fechadepresentaciondelademanda"),
                        unique(cols,duplicate,"fechadepresentaciondelademanda"),wb.isDate1904());
                var cancel=rules.mark(cell(row,cols,"cancelado"),cols.get("cancelado"),duplicate.contains("cancelado"));
                var transaction=rules.mark(cell(row,cols,"transaccion"),cols.get("transaccion"),duplicate.contains("transaccion"));
                Boolean transactionValue=HistoricalApprovedRules.importValue("transaccion",transaction);
                if(Boolean.TRUE.equals(presentation.mark().value()))demands++;if(presentation.date()!=null)dateCount++;if(Boolean.TRUE.equals(cancel.value()))cancelTrue++;if(cancel.value()==null)cancelNull++;if(transactionValue==null)transNull++;
                String p=m.get(0)+","+m.get(1)+","+m.get(2);
                boolean unresolvedMarks = false;
                for(var field:new TreeMap<>(HistoricalEligibilityPlanner.FLAGS).entrySet()) {
                    String name=field.getValue();
                    var mark=rules.mark(cell(row,cols,name),cols.get(name),duplicate.contains(name));
                    Boolean importValue=HistoricalApprovedRules.importValue(field.getKey(),mark);
                    unresolvedMarks |= importValue == null;
                    marks.append(m.get(0)).append(',').append(m.get(1)).append(',').append(coordinate(cols.get(name),rowIndex)).append(',')
                            .append(m.get(2)).append(',').append(field.getKey()).append(',').append(value(mark.value())).append(',')
                            .append(mark.cause()).append(',').append(mark.originalType()).append(',').append(mark.originalDigest()).append(',')
                            .append(value(importValue)).append(',').append(HistoricalApprovedRules.importCause(field.getKey(),mark)).append('\n');
                }
                String markState=unresolvedMarks?"MARKS_PENDING":"RESOLVED";
                matrix.append(p).append(',').append(m.get(3)).append(',').append(m.get(4)).append(',').append(m.get(5)).append(',').append(m.get(6)).append(',').append(m.get(11).equals("UNKNOWN")?"REVIEW":"CONFIRMED").append(',').append(m.get(8)).append(",UNKNOWN,").append(markState).append(',').append(m.get(7)).append(',').append(m.get(9)).append(',').append(m.get(10)).append(',').append(m.get(11)).append(',').append(m.get(13)).append(',').append(m.get(14)).append(',').append(value(presentation.mark().value())).append(',').append(presentation.dateState()).append(',').append(presentation.date()==null?"":hash(m.get(2)+"\0"+presentation.date())).append(',').append(value(cancel.value())).append(',').append(value(transactionValue)).append(',').append(m.get(19)).append(',').append(m.get(20)).append('\n');
                for(String cause:(m.get(19)+"|"+m.get(20)).split("\\|"))if(!cause.isEmpty())pending.append(p).append(',').append(cause).append('\n');
                var associated=new ArrayList<com.ffdl.webjudicial.historico.dto.HistoricalReport.Action>();for(String id:ids.getOrDefault(m.get(2),List.of())){var a=rawActions.get(id);if(a==null)throw new IllegalStateException("Procedencia de actuacion no recuperada");associated.add(a);actionMatches++;}
                var lastDate=associated.stream().map(com.ffdl.webjudicial.historico.dto.HistoricalReport.Action::date).max(Comparator.naturalOrder());
                var latest=associated.stream().filter(a->lastDate.isPresent()&&a.date().equals(lastDate.get())).toList();var hints=new TreeSet<Integer>();
                // Solo senales para revision de TODAS las actuaciones de la fecha mas reciente; nunca estado actual aprobado.
                for(var a:latest){String text=reader.normalize(a.description());if(text.contains("procesofinalizado")||text.contains("expedientefinalizado"))hints.add(2);if(text.contains("procesosuspendido"))hints.add(3);if(text.contains("procesoreabierto"))hints.add(4);}
                states.append(p).append(",UNKNOWN,").append(cols.containsKey("estado")).append(',').append(latest.stream().map(a->a.sourceId()).sorted().collect(java.util.stream.Collectors.joining("|"))).append(',').append(hints.stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append(',').append(associated.size()-latest.size()).append(",,CURRENT_STATE_REQUIRES_REVIEW_NO_AUTOMATIC_ASSIGNMENT\n");
                for(var spec:new TreeMap<>(Map.of("juzgados","juzgado","tipos_juicio","tipodejuicio","tipos_garantia","tipodegarantia","oficiales","oficial")).entrySet()) {
                    Cell c=cell(row,cols,spec.getValue());String originalValue=c==null?"":c.getCellType()==CellType.FORMULA?c.getCellFormula():reader.text(c);
                    String digest=hash(raw.snapshot()+"\0"+spec.getKey()+"\0"+originalValue);String ref=proposalByDigest.get(digest);if(ref==null)throw new IllegalStateException("Referencia de catalogo inconsistente");
                    var result=reconciler.reconcile(raw.snapshot(),spec.getKey(),originalValue,c.getCellType(),HistoricalH2a7Reconciliation.nullable(db,spec.getKey()),catalog,null);
                    String normalized=c.getCellType()==CellType.FORMULA?"":reader.normalize(originalValue);String place=coordinate(c.getColumnIndex(),rowIndex);
                    publicCatalog.append(ref).append(',').append(spec.getKey()).append(',').append(m.get(0)).append(',').append(m.get(1)).append(',').append(place).append(',').append(m.get(2)).append(',').append(digest).append(',').append(normalized.isEmpty()?"":result.canonicalDigest()).append(',').append(result.category()).append(',').append(result.databaseCandidates().stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"))).append(',').append(result.category()==HistoricalCatalogReconciler.Category.C_NEW_CANDIDATE).append(",REVIEW_NO_CREATION_NO_MERGE\n");
                    privateCatalog.append(ref).append(',').append(spec.getKey()).append(',').append(m.get(0)).append(',').append(m.get(1)).append(',').append(place).append(',').append(HistoricalH2a7Reconciliation.csvSafe(originalValue)).append(',').append(HistoricalH2a7Reconciliation.csvSafe(normalized)).append(',').append(c.getCellType()==CellType.FORMULA?Base64.getEncoder().encodeToString(originalValue.getBytes(StandardCharsets.UTF_8)):"").append('\n');
                    if(c.getCellType()!=CellType.FORMULA){originals.put(ref,originalValue);kinds.put(ref,spec.getKey());}
                }
            }
        }
        var pairs=new StringBuilder("pair_ref,catalog,left_proposal,right_proposal,comparison,merged,decision\n");int pair=0;
        for(String a:originals.keySet())for(String b:originals.tailMap(a,false).keySet())if(kinds.get(a).equals(kinds.get(b))&&reader.normalize(originals.get(a)).equals(reader.normalize(originals.get(b)))){
            String comparison=originals.get(a).strip().equalsIgnoreCase(originals.get(b).strip())?"CASE_OR_EDGE_WHITESPACE_ONLY":"ACCENT_PUNCTUATION_OR_INTERNAL_SPACING";
            pairs.append("PAIR-").append(++pair).append(',').append(kinds.get(a)).append(',').append(a).append(',').append(b).append(',').append(comparison).append(",false,VERIFY_JUDICIAL_IDENTITY_BEFORE_MERGE\n");
        }
        var confirmed=new StringBuilder("catalog,database_id,match_basis,case_count\n");for(var e:catalog.rows("sucursales").entrySet()){long count=HistoricalH2a7Reconciliation.read(out.resolve("matriz-expedientes.csv")).stream().filter(m->reader.normalize(m.get(3)).equals(reader.normalize(e.getValue()))).count();if(count>0)confirmed.append("sucursales,").append(e.getKey()).append(",VERIFIED_BRANCH_NAME_AND_ID,").append(count).append('\n');}
        HistoricalH2a6Preview.save(out,"matriz-h2a8.csv",matrix.toString());HistoricalH2a6Preview.save(out,"catalogos-procedencia-h2a8.csv",publicCatalog.toString());HistoricalH2a6Preview.save(privateDir,"catalogos-procedencia-privada.csv",privateCatalog.toString());HistoricalH2a6Preview.save(out,"revision-diez-pares.csv",pairs.toString());HistoricalH2a6Preview.save(out,"correspondencias-confirmadas.csv",confirmed.toString());HistoricalH2a6Preview.save(out,"estados-h2a8.csv",states.toString());HistoricalH2a6Preview.save(out,"marcas-h2a8.csv",marks.toString());HistoricalH2a6Preview.save(out,"decisiones-h2a8.csv",pending.toString());
        if(!Arrays.equals(original,Files.readAllBytes(excel)))throw new IllegalStateException();
        String summary="RULE="+HistoricalApprovedRules.VERSION+"\nDRY_RUN=true\nWRITES=0\nDEMANDA_TRUE="+demands+"\nVALID_PRESENTATION_DATES="+dateCount+"\nCANCELADO_TRUE="+cancelTrue+"\nCANCELADO_NULL="+cancelNull+"\nTRANSACCION_NULL="+transNull+"\nCATALOG_PROPOSALS="+proposals.size()+"\nALIAS_PAIRS="+pair+"\nASSOCIATED_ACTION_ORIGINS_VERIFIED="+actionMatches+"\nORIGINAL_UNCHANGED=true\n";
        HistoricalH2a6Preview.save(out,"resumen-h2a8.txt",summary);System.out.print(summary);
    }
    static String value(Boolean v){return v==null?"NULL":v?"TRUE":"FALSE";}
    static boolean unique(Map<String,Integer> cols,Set<String> duplicates,String key){return cols.containsKey(key)&&!duplicates.contains(key);}
    static Cell cell(Row row,Map<String,Integer> cols,String key){Integer i=cols.get(key);return i==null?null:row.getCell(i);}
    static String coordinate(Integer col,int row){return col==null?"ABSENT":org.apache.poi.ss.util.CellReference.convertNumToColString(col)+(row+1);}
}
