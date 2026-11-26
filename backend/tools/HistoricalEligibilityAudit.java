package com.ffdl.webjudicial.historico.service;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Auditor offline: no cambia validadores, no SQL/JDBC, no evaluador Excel, solo CSV anonimos. */
public class HistoricalEligibilityAudit {
    private static final String NS="abogado-ejemplo-h1";
    private static final List<String> CATALOGS=List.of("juzgados","tipos_juicio","tipos_garantia","oficiales","estados");
    private static final Map<String,String> HEADERS=Map.of("juzgados","juzgado","tipos_juicio","tipodejuicio","tipos_garantia","tipodegarantia","oficiales","oficial","estados","estado");
    private static final Map<String,String> FLAGS=Map.of("demanda_presentada","demandapresentada","con_lugar","conlugar","oficios_entregados_juzgado","oficiosentregadosporjuzgado","oficios_bancos_presentados","oficiosdebancospresentado","oficio_salario_presentado","oficiodesalariopresentado","cancelado","cancelado","desistido","desistido","transaccion","transaccion","archivado","archivado");
    private final HistoricalWorkbookReader reader=new HistoricalWorkbookReader();
    private final Map<String,Set<String>> grouped=new TreeMap<>();
    private final List<List<?>> details=new ArrayList<>(),catalogRefs=new ArrayList<>(),flagRefs=new ArrayList<>();
    private final Map<String,Set<String>> rawCauses=new TreeMap<>();
    private final Map<String,Set<String>> scenarioBlocks=new TreeMap<>();
    private final Set<String> multi=new TreeSet<>(),historyReview=new TreeSet<>();
    private final Map<String,Integer> rowsById=new HashMap<>();
    private final Set<String> globalCategories=Set.of("TECHNICAL_GATE","CATALOG_REVIEW","STATE_FLAGS_POLICY");
    public static void main(String[]args){try{new HistoricalEligibilityAudit().run(args);}catch(Exception e){System.err.println("ELIGIBILITY_AUDIT_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    private void issue(String source,int sheet,int row,int column,String origin,String cause,String category,String scope,String action){
        details.add(List.of(source,sheet,row,column,origin,cause,category,scope,action));
        grouped.computeIfAbsent(category+"/"+cause,k->new TreeSet<>()).add(source);
    }
    private void block(String source,String category){scenarioBlocks.computeIfAbsent(source,k->new TreeSet<>()).add(category);}
    private void run(String[]args)throws Exception {
        if(args.length!=3)throw new IllegalArgumentException();
        Path source=Path.of(args[0]),dbPath=Path.of(args[1]),out=Path.of(args[2]);
        byte[] bytes=Files.readAllBytes(source),dbBytes=Files.readAllBytes(dbPath);
        JsonNode db=JsonMapper.builder().build().readTree(dbBytes);
        if(!db.path("database").asString().equals("webjudicial")||!db.path("readOnly").asString().equals("on"))throw new IllegalArgumentException();
        var aliases=new TreeMap<String,String>();var branches=new TreeMap<String,String>();var branchIds=new HashMap<Integer,String>();
        for(var b:db.path("catalogs").path("sucursales")) {
            int id=b.path("id").asInt();String name=b.path("nombre").asString(),ref=hash("postgresql:127.0.0.1:5433/webjudicial/public.sucursales/"+id);
            aliases.put(name,ref);branches.put(ref,name);branchIds.put(id,ref);
        }
        var occupied=new TreeMap<String,List<Range>>();branches.keySet().forEach(k->occupied.put(k,new ArrayList<>()));
        for(var o:db.path("occupancy"))occupied.get(branchIds.get(o.path("sucursal_id").asInt())).add(new Range(o.path("correlativo").asInt(),o.path("correlativo").asInt()));
        Instant captured=Instant.ofEpochSecond(db.path("capturedEpoch").asLong());
        var catalog=new BranchCatalog(aliases);var inventory=new Inventory(hash("readonly:127.0.0.1:5433/webjudicial/public.casos"),captured,occupied);
        var h12=new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader));
        var planner=new HistoricalBatchPlanner(reader,h12);
        var preview=planner.preview(bytes,NS,"",catalog,inventory,null,hash("offline-review-not-an-authenticated-import-user"),captured);
        var batch=preview.batch();var plan=preview.h12();
        if(plan.reconciliation().cases().size()!=41)throw new IllegalStateException("Cantidad de casos inesperada");
        var matrix=new ArrayList<List<?>>();var catalogSummary=new ArrayList<List<?>>();var orphanRows=new ArrayList<List<?>>();
        for(var c:plan.reconciliation().cases())rowsById.put(c.sourceId(),c.location().row());
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for(var c:plan.reconciliation().cases()) {
                String id=c.sourceId();var loc=c.location();Sheet sheet=wb.getSheetAt(loc.sheet()-1);Row row=sheet.getRow(loc.row()-1);
                var header=reader.findHeader(sheet,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),loc.sheet()-1);
                var columns=new TreeMap<String,Integer>();for(Cell cell:sheet.getRow(header.row()))columns.put(reader.normalize(reader.text(cell)),cell.getColumnIndex());
                var distribution=batch.distribution().cases().stream().filter(x->x.sourceId().equals(id)).findFirst().orElseThrow();
                var assessment=batch.feasibility().cases().stream().filter(x->x.sourceId().equals(id)).findFirst().orElseThrow();
                var number=plan.numbers().stream().filter(n->n.sourceId().equals(id)).findFirst().orElseThrow();
                var change=batch.changes().stream().filter(x->x.sourceId().equals(id)&&x.kind()==Kind.CASO).findFirst().orElseThrow();
                for(String cause:change.causes())rawCauses.computeIfAbsent(cause,k->new TreeSet<>()).add(id);
                for(String cause:List.of("PREVIEW_ALWAYS_REVIEW_NO_READY_PATH","IDEMPOTENCY_LEDGER_NOT_DEPLOYED","AUTHENTICATED_IMPORT_ACTOR_NOT_BOUND","HISTORICAL_WRITER_AND_PROVENANCE_CONTRACT_NOT_IMPLEMENTED"))
                    issue(id,loc.sheet(),loc.row(),0,"PLANNER",cause,"TECHNICAL_GATE","LOTE","Preparar_y_revisar_mecanismo_transaccional_futuro_sin_activar_escrituras");
                block(id,"TECHNICAL_GATE");
                var catalogStates=new ArrayList<String>();
                for(String kind:CATALOGS) {
                    String key=HEADERS.get(kind);Integer col=columns.get(key);Cell cell=col==null?null:row.getCell(col);
                    String state,digest="",candidates="";
                    if(reader.blank(cell))state=kind.equals("estados")?"STATE_POLICY_NO_EXPLICIT_SOURCE":"SOURCE_ABSENT_NULLABLE";
                    else if(cell.getCellType()==CellType.FORMULA){state="SOURCE_FORMULA_REQUIRES_VERIFIED_REFERENCE";digest=hash(plan.snapshot()+"\0"+kind+"\0FORMULA\0"+cell.getCellFormula());}
                    else {
                        String text=reader.text(cell);digest=hash(plan.snapshot()+"\0"+kind+"\0"+text);
                        var matches=new ArrayList<Integer>();for(var candidate:db.path("catalogs").path(kind))if(reader.normalize(candidate.path("nombre").asString()).equals(reader.normalize(text)))matches.add(candidate.path("id").asInt());
                        state=matches.isEmpty()?"NO_DATABASE_COUNTERPART":matches.size()==1?"EXACT_CANDIDATE_NOT_APPROVED":"AMBIGUOUS_DATABASE_COUNTERPART";
                        candidates=matches.stream().map(Object::toString).collect(Collectors.joining("|"));
                    }
                    catalogStates.add(kind+":"+state);
                    int limit=kind.equals("juzgados")?150:kind.equals("oficiales")?100:kind.equals("estados")?60:80;
                    int length=cell==null||cell.getCellType()==CellType.FORMULA?-1:reader.text(cell).length();
                    catalogRefs.add(List.of(id,loc.sheet(),loc.row(),col==null?0:col+1,kind,cell==null?"ABSENT":cell.getCellType(),digest,state,candidates,length,limit));
                    if(length>limit)issue(id,loc.sheet(),loc.row(),col+1,"CATALOG",kind+":LITERAL_EXCEEDS_DATABASE_LENGTH","PERSISTENCE_ERROR","CATALOGO_SI_SE_CREA_LITERAL","Revisar_denominacion_canonica_no_truncar_ni_modificar_esquema");
                    if(!state.equals("SOURCE_ABSENT_NULLABLE")) {
                        String category=kind.equals("estados")?"STATE_FLAGS_POLICY":"CATALOG_REVIEW";
                        block(id,category);issue(id,loc.sheet(),loc.row(),col==null?0:col+1,"CATALOG",kind+":"+state,"MANUAL_CONFIRMATION","CASO","Revisar_referencia_y_aprobar_catalogo_o_tratamiento_NULL_con_procedencia");
                    }
                }
                for(var flag:new TreeMap<>(FLAGS).entrySet()) {
                    Integer col=columns.get(flag.getValue());Cell cell=col==null?null:row.getCell(col);
                    String shape=col==null?"COLUMN_ABSENT":shape(cell);flagRefs.add(List.of(id,loc.row(),col==null?0:col+1,flag.getKey(),shape));
                }
                block(id,"STATE_FLAGS_POLICY");
                issue(id,loc.sheet(),loc.row(),0,"POLICY","EXPLICIT_STATE_TRANSACTION_ARCHIVED_AND_BOOLEAN_ENCODING","MANUAL_CONFIRMATION","CASO","Confirmar_estado_y_significado_de_marcas_vacios_y_flags_no_presentes_sin_aplicar_defaults");
                if(assessment.historicalUpdated().state().equals("REVIEW")) {
                    block(id,"OPTIONAL_HISTORICAL_DATE");
                    issue(id,loc.sheet(),loc.row(),columns.getOrDefault("fechadeactualizacion",-1)+1,"PROVENANCE",assessment.historicalUpdated().cause(),"MANUAL_CONFIRMATION","PROCEDENCIA_OPCIONAL","Conservar_formula_como_evidencia_y_revisar_fecha_sin_sustituir_por_actuacion_o_importacion");
                }
                for(String cause:distribution.causes())if(!cause.equals("DRY_RUN_ONLY_CASE_TOTAL_AND_SOLIDARY_RESPONSIBILITY_PRESERVED")) {
                    block(id,"SPECIFIC_DATA");issue(id,loc.sheet(),loc.row(),0,"DISTRIBUTION",cause,"MANUAL_CONFIRMATION","CASO","Resolver_incidencia_local_sin_compensar_importes_ni_inventar_integrantes");
                }
                issue(id,loc.sheet(),loc.row(),0,"DISTRIBUTION","DRY_RUN_ONLY_CASE_TOTAL_AND_SOLIDARY_RESPONSIBILITY_PRESERVED","INFORMATION","LOTE","Conservar_no_es_error_del_dato");
                for(var f:batch.fields())if(f.sourceId().equals(id)&&(f.state()==FieldState.REVIEW||f.state()==FieldState.BLOCKED)) {
                    boolean reference=f.target().equals("demandados.saldo_sistema")||f.target().equals("NONE.total_a_cobrar")||f.cause().equals("NO_RECALCULATION_OR_DIRECT_WRITE_ALLOWED");
                    String category=f.state()==FieldState.BLOCKED?"PERSISTENCE_ERROR":reference?"INFORMATION":"MANUAL_CONFIRMATION";
                    issue(id,loc.sheet(),loc.row(),f.column(),f.target(),f.cause(),category,reference?"REFERENCIA_NO_ADITIVA":"CASO_O_PROCEDENCIA",
                            reference?"Comparar_con_derivados_H2A5_y_conservar_original_no_sumar_dos_veces_no_descartar_automaticamente":"Revisar_segundo_nivel_por_campo_la_causa_generica_no_demuestra_un_error_SQL");
                }
                long linkedActions=batch.actionPlan().actions().stream().filter(a->id.equals(a.caseSourceId())&&a.state()==HistoricalActionReport.State.ASSOCIATED).count();
                long pendingActions=batch.actionPlan().actions().stream().filter(a->id.equals(a.caseSourceId())&&a.state()==HistoricalActionReport.State.PENDING).count();
                long omittedActions=batch.actionPlan().actions().stream().filter(a->id.equals(a.caseSourceId())&&a.state()==HistoricalActionReport.State.OMITTED).count();
                long linkedSheets=batch.actionPlan().sheets().stream().filter(s->id.equals(s.caseSourceId())).count();
                if(pendingActions+omittedActions>0)historyReview.add(id);
                if(distribution.parties().members().size()>1) {
                    multi.add(id);issue(id,loc.sheet(),loc.row(),0,"MODEL","GROUP_ENTITY_AND_REQUIRED_GROUP_CODE_IF_APPLICABLE","CONDITIONAL_REVIEW","GRUPO_SI_ES_NECESARIO","Confirmar_si_requiere_entidad_Grupo_y_codigo_unico_no_usar_codigo_de_credito_como_sustituto");
                }
                String corr=number.historicalState().equals("VALID")?number.historicalDigest():hash(plan.snapshot()+"\0"+id+"\0PROPOSAL\0"+number.proposed());
                String causeSet=change.causes().stream().collect(Collectors.joining("|"));
                String actionsNeeded=scenarioBlocks.get(id).stream().map(k->switch(k){
                    case "TECHNICAL_GATE"->"REVISAR_RUTA_READY_ADAPTADOR_LEDGER_Y_ACTOR_SIN_ACTIVAR_ESCRITURAS";
                    case "CATALOG_REVIEW"->"APROBAR_CORRESPONDENCIAS_O_TRATAMIENTO_NULL_CON_PROCEDENCIA";
                    case "STATE_FLAGS_POLICY"->"CONFIRMAR_ESTADO_MARCAS_X_VACIOS_TRANSACCION_Y_ARCHIVADO";
                    case "OPTIONAL_HISTORICAL_DATE"->"REVISAR_FECHA_HISTORICA_OPCIONAL_SIN_SUSTITUIR_POR_ACTUACION";
                    case "SPECIFIC_DATA"->"RESOLVER_CAUSAS_LOCALES_EN_INCIDENCIAS_CLASIFICADAS";
                    default->throw new IllegalStateException();
                }).collect(Collectors.joining("|"))+ (pendingActions+omittedActions>0?"|REVISAR_ACTUACIONES_LOCALES":"")+(multi.contains(id)?"|CONFIRMAR_NECESIDAD_DE_GRUPO_Y_CODIGO_SI_PROCEDE":"");
                matrix.add(List.of(loc.sheet(),loc.row(),id,branches.getOrDefault(number.branchRef(),"SIN_IDENTIFICAR"),"COR-"+corr.substring(0,12),number.state(),
                        distribution.parties().state().equals("CONFIRMED")?distribution.parties().members().size():"DESCONOCIDA",
                        distribution.balances().stream().filter(b->b.saldo()!=null).count(),distribution.balances().stream().filter(b->b.total()!=null).count(),
                        distribution.state(),linkedSheets,linkedActions,pendingActions,omittedActions,"sucursal:RESOLVED|"+String.join("|",catalogStates),change.state(),causeSet,actionsNeeded));
            }
            for(var s:batch.actionPlan().sheets())if(s.caseSourceId()==null) {
                var original=plan.reconciliation().sheets().stream().filter(v->v.sourceId().equals(s.sourceId())).findFirst().orElseThrow();
                String candidates=original.candidates().stream().map(id->Objects.toString(rowsById.get(id),"UNKNOWN")).sorted().collect(Collectors.joining("|"));
                long pending=batch.actionPlan().actions().stream().filter(a->a.location().sheet()==s.location().sheet()&&a.state()==HistoricalActionReport.State.PENDING).count();
                orphanRows.add(List.of(s.location().sheet(),s.location().row(),s.sourceId(),s.cause(),candidates,pending,"NO_PARENT_CASE","NO_CASE_LEVEL_ORPHAN_CAUSE_ADDED"));
            }
            for(var a:batch.actionPlan().actions()) {
                if(a.state()==HistoricalActionReport.State.ASSOCIATED) {
                    issue(a.caseSourceId(),a.location().sheet(),a.location().row(),0,"ACTION:"+a.sourceId(),"HISTORICAL_AUTHOR_UNKNOWN_SCOPE_ALREADY_CASE","INFORMATION","PROCEDENCIA_ACTUACION","Conservar_autor_historico_desconocido_y_distinguir_usuario_importador_autenticado");
                    continue;
                }
                String classification=a.cause().equals("ASSOCIATION_REQUIRES_REVIEW")?"MANUAL_CONFIRMATION":"PERSISTENCE_ERROR";
                details.add(List.of(Objects.toString(a.caseSourceId(),"NO_VERIFIED_CASE"),a.location().sheet(),a.location().row(),0,"ACTION:"+a.sourceId(),a.cause(),classification,"SOLO_ACTUACION_NO_CASOS_AJENOS","Conservar_pendiente_o_descartada_segun_lector_no_asociar_por_nombre"));
            }
        }
        Files.createDirectories(out);
        write(out,"matriz-expedientes.csv",List.of("sheet","row","case_source_id","sucursal","correlativo_anonimizado","correlativo_state","demandados","saldos_base_calculados","totales_individuales_completos","distribucion_state","fichas_vinculadas","actuaciones_vinculadas","actuaciones_pendientes_locales","actuaciones_omitidas_locales","catalogos","estado_actual","causas_exactas_actuales","acciones_para_resolver"),matrix);
        write(out,"incidencias-clasificadas.csv",List.of("case_source_id","sheet","row","column","origin","cause","classification","scope","required_action"),details);
        var actionGroups=new TreeMap<String,List<List<?>>>();
        for(var d:details)if(d.get(4).toString().startsWith("ACTION:"))actionGroups.computeIfAbsent(d.get(6)+"/"+d.get(5),k->new ArrayList<>()).add(d);
        var actionSummary=new ArrayList<List<?>>();
        actionGroups.forEach((key,values)->{
            String[] parts=key.split("/",2);
            var known=values.stream().map(v->v.getFirst().toString()).filter(rowsById::containsKey).collect(Collectors.toSet());
            actionSummary.add(List.of(parts[0],parts[1],values.size(),known.size(),values.stream().filter(v->!rowsById.containsKey(v.getFirst().toString())).count(),
                    known.stream().map(rowsById::get).sorted().map(Object::toString).collect(Collectors.joining("|")),
                    values.stream().map(v->v.get(1)+":"+v.get(2)).collect(Collectors.joining("|"))));
        });
        write(out,"actuaciones-incidencias-agrupadas.csv",List.of("classification","cause","action_records","distinct_verified_cases","actions_without_verified_case","summary_rows","sheet_row_locations"),actionSummary);
        write(out,"referencias-catalogos.csv",List.of("case_source_id","sheet","row","column","catalog","cell_type","reference_digest","comparison_state","candidate_db_ids","source_literal_length","database_name_limit"),catalogRefs);
        write(out,"marcas-por-expediente.csv",List.of("case_source_id","row","column","flag","source_shape"),flagRefs);
        write(out,"fichas-sin-asociacion.csv",List.of("sheet","row","sheet_source_id","cause","candidate_summary_rows_not_links","pending_actions","parent_case","isolation"),orphanRows);
        var groups=new ArrayList<List<?>>();grouped.forEach((k,v)->{String[]f=k.split("/",2);groups.add(List.of(f[0],f[1],v.size(),v.stream().map(rowsById::get).sorted().map(Object::toString).collect(Collectors.joining("|"))));});
        write(out,"causas-agrupadas.csv",List.of("classification","cause","affected_distinct_cases","summary_rows"),groups);
        var raw=new ArrayList<List<?>>();rawCauses.forEach((k,v)->raw.add(List.of(k,v.size(),v.stream().map(rowsById::get).sorted().map(Object::toString).collect(Collectors.joining("|")))));
        write(out,"causas-actuales-agrupadas.csv",List.of("cause","affected_distinct_cases","summary_rows"),raw);
        for(String kind:CATALOGS){var refs=catalogRefs.stream().filter(v->v.get(4).equals(kind)).toList();catalogSummary.add(List.of(kind,db.path("catalogs").path(kind).size(),refs.stream().filter(v->!v.get(6).equals("")).count(),refs.stream().map(v->v.get(6)).filter(v->!v.equals("")).distinct().count(),refs.stream().filter(v->v.get(7).equals("NO_DATABASE_COUNTERPART")).count(),refs.stream().filter(v->v.get(7).equals("SOURCE_FORMULA_REQUIRES_VERIFIED_REFERENCE")).count(),refs.stream().filter(v->v.get(7).equals("SOURCE_ABSENT_NULLABLE")||v.get(7).equals("STATE_POLICY_NO_EXPLICIT_SOURCE")).count()));}
        write(out,"catalogos-resumen.csv",List.of("catalog","db_entries","source_references","distinct_source_digests","literal_references_without_counterpart","formula_references","absent_source_references"),catalogSummary);
        var scenarios=new ArrayList<List<?>>();
        scenarios.add(List.of("ACTUAL_SIN_CAMBIOS",0,"Estado_incondicional_REVIEW_y_reservas_globales_vigentes"));
        for(String category:List.of("TECHNICAL_GATE","CATALOG_REVIEW","STATE_FLAGS_POLICY","OPTIONAL_HISTORICAL_DATE","SPECIFIC_DATA"))scenarios.add(List.of("RESOLVER_SOLO_"+category,eligible(Set.of(category)),"Resto_de_categorias_sigue_pendiente_no_es_promocion_real"));
        long global=eligible(globalCategories);scenarios.add(List.of("RESOLVER_TECNICA_CATALOGOS_Y_FLAGS",global,"Aun_pendientes_fechas_historicas_y_datos_locales"));
        var resolved=new HashSet<>(globalCategories);resolved.add("OPTIONAL_HISTORICAL_DATE");
        long conditional=eligible(resolved);scenarios.add(List.of("MAS_REVISION_DE_FECHA_HISTORICA_OPCIONAL",conditional,"Candidatos_condicionados_a_aprobaciones_no_listos_actuales"));
        long withGroup=scenarioBlocks.entrySet().stream().filter(e->resolved.containsAll(e.getValue())&&!multi.contains(e.getKey())).count();
        scenarios.add(List.of("SI_ADEMAS_TODOS_LOS_MULTIPLES_REQUIEREN_GRUPO_SIN_CODIGO",withGroup,"Hipotesis_condicional_no_nueva_regla_de_validacion"));
        long history=scenarioBlocks.entrySet().stream().filter(e->resolved.containsAll(e.getValue())&&!historyReview.contains(e.getKey())).count();
        scenarios.add(List.of("SI_SE_EXIGE_HISTORIAL_LOCAL_COMPLETO",history,"Excluye_casos_con_actuaciones_locales_invalidas_no_fichas_huerfanas_ajenas"));
        var all=new HashSet<>(resolved);all.add("SPECIFIC_DATA");scenarios.add(List.of("RESOLVER_TODAS_LAS_CATEGORIAS_DE_CASO",eligible(all),"Techo_condicionado_no_prueba_persistencia_ni_resuelve_acciones_ambiguas"));
        write(out,"escenarios-condicionados.csv",List.of("scenario","conditional_case_candidates","assumptions"),scenarios);
        validateOrphanIsolation();
        if(!Arrays.equals(bytes,Files.readAllBytes(source)))throw new IllegalStateException("Origen modificado externamente");
        String summary="DRY_RUN=true\nWRITES=0\nRULE="+HistoricalBatchPlanner.RULE_VERSION+"\nSOURCE_SHA256="+plan.snapshot()+"\nDB_SNAPSHOT_SHA256="+hash(new String(dbBytes,java.nio.charset.StandardCharsets.UTF_8))+"\nDB_READ_ONLY="+db.path("readOnly").asString()+"\nCASES="+matrix.size()+"\nCURRENT_READY=0\nCURRENT_REVIEW="+batch.changes().stream().filter(c->c.kind()==Kind.CASO&&c.state()==State.REVIEW).count()+"\nCURRENT_BLOCKED="+batch.changes().stream().filter(c->c.kind()==Kind.CASO&&c.state()==State.BLOCKED).count()+"\nIDENTIFIED_MEMBERS="+batch.distribution().identifiedMembers()+"\nCOMPLETE_INDIVIDUAL_TOTALS="+batch.distribution().cases().stream().flatMap(c->c.balances().stream()).filter(b->b.total()!=null).count()+"\nFINANCIAL_PROPOSED_CASES="+batch.distribution().cases().stream().filter(c->c.state().equals("PROPOSED")).count()+"\nFINANCIAL_REVIEW_CASES="+batch.distribution().cases().stream().filter(c->c.state().equals("REVIEW")).count()+"\nLINKED_SHEETS="+batch.actionPlan().sheets().stream().filter(s->s.caseSourceId()!=null).count()+"\nORPHAN_SHEETS="+orphanRows.size()+"\nASSOCIATED_ACTIONS="+batch.actionPlan().associated()+"\nPENDING_ACTIONS="+batch.actionPlan().pending()+"\nLOCAL_ACTION_REVIEW_CASES="+historyReview.size()+"\nMULTIPLE_PARTY_CASES="+multi.size()+"\nSYNTHETIC_ORPHAN_ISOLATION=PASS\nORIGINAL_UNCHANGED=true\n";
        Files.writeString(out.resolve("resumen.txt"),summary,StandardOpenOption.CREATE_NEW);System.out.print(summary);
    }
    private long eligible(Set<String> resolved){return scenarioBlocks.values().stream().filter(resolved::containsAll).count();}
    private String shape(Cell c){
        if(reader.blank(c))return "BLANK";
        if(c.getCellType()==CellType.FORMULA)return "FORMULA_NOT_EVALUATED";
        if(c.getCellType()==CellType.BOOLEAN)return "NATIVE_BOOLEAN";
        if(c.getCellType()==CellType.NUMERIC)return DateUtil.isCellDateFormatted(c)?"NATIVE_DATE":"NUMBER_NOT_BOOLEAN";
        String t=reader.text(c).strip().toUpperCase(Locale.ROOT);
        if(Set.of("X","SI","SÍ","NO","V","F","TRUE","FALSE","✓","✔","√","-","--","- -").contains(t))return "TOKEN_"+t.replace(" ","_");
        return c.getCellType()==CellType.STRING?"OTHER_TEXT_REQUIRES_REVIEW":"UNSUPPORTED_CELL_TYPE";
    }
    private static void write(Path out,String name,List<String>header,List<List<?>>rows)throws IOException {
        var csv=new StringBuilder(String.join(",",header)).append('\n');
        for(var row:rows){if(row.size()!=header.size())throw new IllegalArgumentException("Columnas de auditoria inconsistentes");for(int i=0;i<row.size();i++){if(i>0)csv.append(',');String v=Objects.toString(row.get(i),"");csv.append('"').append(v.replace("\"","\"\"")).append('"');}csv.append('\n');}
        Files.writeString(out.resolve(name),csv.toString(),StandardOpenOption.CREATE_NEW);
    }
    private void validateOrphanIsolation()throws Exception {
        try(var w=new XSSFWorkbook()) {
            var s=w.createSheet("Resumen");var h=s.createRow(0);String[] labels={"Correlativo fisico","Sucursal","No.De expediente","ultima gestion","Demandados"};
            for(int i=0;i<labels.length;i++)h.createCell(i).setCellValue(labels[i]);
            var row=s.createRow(1);row.createCell(0).setCellValue(1);row.createCell(1).setCellValue("Sintetica");row.createCell(2).setCellValue("SYNTHETIC_CASE");row.createCell(3).setCellFormula("Ficha!C6");row.createCell(4).setCellValue("Persona Sintetica");
            var f=w.createSheet("Ficha");var fh=f.createRow(4);fh.createCell(1).setCellValue("FECHA");fh.createCell(2).setCellValue("GESTIONES");var a=f.createRow(5);a.createCell(1).setCellValue("2026-11-01");a.createCell(2).setCellValue("Actuacion sintetica");
            String ref=hash("synthetic-branch");var catalog=new BranchCatalog(Map.of("Sintetica",ref));var now=Instant.parse("2026-11-18T00:00:00Z");var inv=new Inventory(hash("synthetic-db"),now,Map.of(ref,List.of()));
            var p=new HistoricalBatchPlanner(reader,new HistoricalMigrationPlanner(reader,new HistoricalReconciliation(reader)));
            var b=p.preview(toBytes(w),"synthetic-isolation","",catalog,inv,null,hash("actor"),now).batch();
            var orphan=w.createSheet("Huerfana");var oh=orphan.createRow(4);oh.createCell(1).setCellValue("FECHA");oh.createCell(2).setCellValue("GESTIONES");var oa=orphan.createRow(5);oa.createCell(1).setCellValue("2026-11-02");oa.createCell(2).setCellValue("Sin caso verificado");
            var after=p.preview(toBytes(w),"synthetic-isolation","",catalog,inv,null,hash("actor"),now).batch();
            var beforeCauses=b.changes().stream().filter(c->c.kind()==Kind.CASO).map(Change::causes).toList();
            var afterCauses=after.changes().stream().filter(c->c.kind()==Kind.CASO).map(Change::causes).toList();
            if(!beforeCauses.equals(afterCauses)||b.actionPlan().associated()!=1||after.actionPlan().associated()!=1||after.actionPlan().sheets().stream().filter(x->x.caseSourceId()==null).count()!=1)throw new IllegalStateException("Aislamiento de huerfana no confirmado");
        }
    }
    private byte[] toBytes(XSSFWorkbook w)throws IOException{var out=new ByteArrayOutputStream();w.write(out);return out.toByteArray();}
}
