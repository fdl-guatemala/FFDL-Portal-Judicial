package com.ffdl.webjudicial.historico.service;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import com.ffdl.webjudicial.historico.service.HistoricalCatalogReview.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;

/** Informe H2A.10. Textos originales solo en directorio privado externo; sin SQL de escritura. */
public class HistoricalH2a10Review {
    public static void main(String[]args){try{run(args);}catch(Exception e){System.err.println("H2A10_REVIEW_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    static void run(String[]args)throws Exception {
        HistoricalH2a9Preview.run(args);
        Path excel=Path.of(args[0]),out=Path.of(args[2]),privateDir=Path.of(args[3]);
        var db=tools.jackson.databind.json.JsonMapper.builder().build().readTree(Files.readAllBytes(Path.of(args[1])));
        var entries=new TreeMap<String,Map<Integer,String>>();for(String kind:List.of("sucursales","estados","juzgados","tipos_juicio","tipos_garantia","oficiales")){var values=new TreeMap<Integer,String>();for(var row:db.path("catalogs").path(kind))values.put(row.path("id").asInt(),row.path("nombre").asString());entries.put(kind,values);}
        var catalog=new CatalogSnapshot(hash(Files.readString(Path.of(args[1]))),java.time.Instant.ofEpochSecond(db.path("capturedEpoch").asLong()),true,entries);
        String source=null;for(String line:Files.readAllLines(out.resolve("resumen.txt")))if(line.startsWith("SOURCE_SHA256="))source=line.substring(14);requireHash(source);
        byte[] bytes=Files.readAllBytes(excel);if(!source.equals(HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))))throw new IllegalArgumentException("Origen cambiado");
        var matrix=read(out.resolve("matriz-expedientes.csv"));var cases=new TreeMap<String,List<String>>();for(var m:matrix)if(cases.putIfAbsent(m.get(2),m)!=null)throw new IllegalArgumentException();
        var values=new TreeMap<String,String>();for(var r:read(privateDir.resolve("catalogos-originales-base64.csv")))values.put(r.get(0),new String(Base64.getDecoder().decode(r.get(2)),StandardCharsets.UTF_8));
        var occurrences=read(out.resolve("catalogos-procedencia-h2a8.csv"));var locations=new TreeMap<String,List<Usage>>();
        var rawValues=new TreeMap<String,Set<String>>();var rawCsv=new StringBuilder("proposal_ref,catalog,sheet,row,cell,source_id,original_utf8_base64,raw_value_digest\n");
        var reader=new HistoricalWorkbookReader();
        try(var wb=new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))){
            for(var o:occurrences){var m=cases.get(o.get(5));if(m==null)throw new IllegalArgumentException();int sheet=Integer.parseInt(o.get(2)),row=Integer.parseInt(o.get(3));
                if(sheet!=Integer.parseInt(m.get(0))||row!=Integer.parseInt(m.get(1)))throw new IllegalArgumentException("Caso y celda contradictorios");
                var address=new org.apache.poi.ss.util.CellReference(o.get(4));var cell=wb.getSheetAt(sheet-1).getRow(row-1).getCell(address.getCol());
                String raw=cell.getCellType()==CellType.FORMULA?cell.getCellFormula():cell.getStringCellValue();
                String logical=cell.getCellType()==CellType.FORMULA?raw:reader.text(cell);
                if(!logical.equals(values.get(o.get(0)))||!hash(source+"\0"+o.get(1)+"\0"+logical).equals(o.get(6)))throw new IllegalArgumentException("Propuesta no vinculada a origen");
                locations.computeIfAbsent(o.get(0),k->new ArrayList<>()).add(new Usage(o.get(5),sheet,row,o.get(4),m.get(6).equals("VALIDATED")));
                rawValues.computeIfAbsent(o.get(0),k->new TreeSet<>()).add(raw);
                rawCsv.append(o.get(0)).append(',').append(o.get(1)).append(',').append(sheet).append(',').append(row).append(',').append(o.get(4)).append(',').append(o.get(5)).append(',').append(Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8))).append(',').append(hash(source+"\0raw-catalog-cell\0"+sheet+"\0"+row+"\0"+o.get(4)+"\0"+raw)).append('\n');
            }
        }
        var proposals=new ArrayList<Proposal>();for(var p:read(out.resolve("catalogos-propuestas.csv")))proposals.add(new Proposal(p.get(0),p.get(1),values.get(p.get(0)),p.get(4).equals("SOURCE_FORMULA_REQUIRES_VERIFICATION")?CellType.FORMULA:CellType.STRING,locations.get(p.get(0))));
        var nullable=new TreeSet<String>();for(String kind:List.of("juzgados","tipos_juicio","tipos_garantia","oficiales"))if(HistoricalH2a7Reconciliation.nullable(db,kind))nullable.add(kind);
        var service=new HistoricalCatalogReview();var decisions=service.review(source,proposals,catalog,nullable);
        String header="proposal_ref,catalog,original_ref,normalized_proposal_ref,case_count,validated_cases,review_cases,source_cells,action,reason,approval_required,priority,exclusive_bucket,possible_variant_refs,existing_candidate_ids,proposed_reference_key,raw_original_variants\n";
        var publicTable=new StringBuilder(header);var privateTable=new StringBuilder("proposal_ref,catalog,original_logical_value,proposed_display,case_count,validated_cases,review_cases,source_cells,action,reason,approval_required,priority,possible_variant_refs,existing_candidate_ids,approved,raw_original_variants_base64\n");
        var privateMarkdown=new StringBuilder("# H2A.10 — Revisión privada de catálogos (sin aprobaciones aplicadas)\n\nOriginales exactos por celda: originales-exactos-base64.csv. Las fórmulas se muestran como texto y no se evaluaron.\n\n| Ref | Catálogo | Valor histórico | Propuesta de formato | Expedientes (validados/revisión) | Hoja/celda | Acción | Motivo | Aprobación |\n|---|---|---|---|---|---|---|---|---|\n");
        var variants=new StringBuilder("pair_ref,catalog,left_proposal,right_proposal,format_difference,left_validated,right_validated,merged,decision\n");int pairs=0;
        for(var d:decisions){var p=d.proposal();String coordinate=coordinates(p.usages());String variantRefs=String.join("|",d.variantRefs());String candidateIds=d.existingCandidates().stream().map(Object::toString).collect(java.util.stream.Collectors.joining("|"));
            String originalRef=hash(source+"\0"+p.catalog()+"\0"+p.original());String proposedKey="CATREF-"+originalRef;
            String line=p.ref()+","+p.catalog()+",ORIGINAL-"+originalRef+","+(d.proposedDisplay().isEmpty()?"":"FORMAT-"+hash(d.proposedDisplay()))+","+d.allCases()+","+d.validatedCases()+","+d.reviewCases()+","+coordinate+","+d.action()+","+d.reason()+","+d.approvalRequired()+","+d.priority()+","+d.exclusiveBucket()+","+variantRefs+","+candidateIds+","+proposedKey+","+rawValues.get(p.ref()).size()+"\n";
            publicTable.append(line);
            privateTable.append(p.ref()).append(',').append(p.catalog()).append(',').append(privateText(p.original())).append(',').append(privateText(d.proposedDisplay())).append(',').append(d.allCases()).append(',').append(d.validatedCases()).append(',').append(d.reviewCases()).append(',').append(coordinate).append(',').append(d.action()).append(',').append(d.reason()).append(',').append(d.approvalRequired()).append(',').append(d.priority()).append(',').append(variantRefs).append(',').append(candidateIds).append(",false,").append(rawValues.get(p.ref()).stream().map(v->Base64.getEncoder().encodeToString(v.getBytes(StandardCharsets.UTF_8))).collect(java.util.stream.Collectors.joining("|"))).append('\n');
            privateMarkdown.append('|').append(p.ref()).append('|').append(p.catalog()).append('|').append(md(p.type()==CellType.FORMULA?"FÓRMULA (no evaluada): "+p.original():p.original())).append('|').append(md(d.proposedDisplay())).append('|').append(d.allCases()).append(" (").append(d.validatedCases()).append('/').append(d.reviewCases()).append(")|").append(coordinate).append('|').append(d.action()).append('|').append(reason(d)).append('|').append(d.approvalRequired()?"Sí":"No").append("|\n");
            for(String other:d.variantRefs())if(p.ref().compareTo(other)<0){var right=decisions.stream().filter(v->v.proposal().ref().equals(other)).findFirst().orElseThrow();String difference=d.proposedDisplay().equalsIgnoreCase(right.proposedDisplay())?"CASE_OR_WHITESPACE_ONLY":"ACCENTS_OR_PUNCTUATION_REQUIRE_REVIEW";
                variants.append("PAIR-").append(++pairs).append(',').append(p.catalog()).append(',').append(p.ref()).append(',').append(other).append(',').append(difference).append(',').append(d.validatedCases()).append(',').append(right.validatedCases()).append(",false,IDENTITY_APPROVAL_REQUIRED_NO_AUTOMATIC_MERGE\n");}
        }
        save(out,"decisiones-catalogos.csv",publicTable.toString());save(privateDir,"decisiones-catalogos-originales.csv",privateTable.toString());save(privateDir,"revision-para-aprobacion.md",privateMarkdown.toString());save(privateDir,"originales-exactos-base64.csv",rawCsv.toString());save(out,"variantes-pendientes.csv",variants.toString());
        for(String kind:List.of("juzgados","tipos_juicio","tipos_garantia","oficiales")){var grouped=new StringBuilder(header);for(var line:publicTable.toString().split("\n"))if(line.startsWith("PROPOSAL-")&&line.split(",",3)[1].equals(kind))grouped.append(line).append('\n');save(out,"catalogo-"+kind+".csv",grouped.toString());}
        var caseFacts=new ArrayList<CaseFacts>();for(var m:matrix){var refs=occurrences.stream().filter(o->o.get(5).equals(m.get(2))).map(List::getFirst).distinct().sorted().toList();if(refs.size()!=4)throw new IllegalArgumentException("Inventario de catalogos incompleto");
            var nonCatalog=new TreeSet<String>();for(String issue:split(m.get(20)))if(!isCatalogIssue(issue))nonCatalog.add(issue);for(String issue:split(m.get(21)))nonCatalog.add("TECHNICAL/"+issue);
            caseFacts.add(new CaseFacts(m.get(2),m.get(6).equals("VALIDATED"),m.get(5),refs,split(m.get(19)),List.copyOf(nonCatalog)));}
        var simulations=new StringBuilder("scenario,sheet,row,source_id,sucursal,correlativo_anonimo,source_validated,catalogs_would_resolve,pending_catalog_refs,non_catalog_issues,source_issues,potential_READY_conditional,actual_status,actual_READY\n");
        var scenarios=new StringBuilder("scenario,case_count,catalogs_resolved_all,catalogs_resolved_validated,ready_after_catalogs_alone_conditional,actual_READY\n");
        for(var scenario:Scenario.values()){var evaluated=service.simulate(caseFacts,decisions,scenario);long resolved=evaluated.stream().filter(Simulation::catalogsWouldResolve).count(),validated=evaluated.stream().filter(s->s.catalogsWouldResolve()&&s.sourceValidated()).count(),potential=evaluated.stream().filter(Simulation::potentialReady).count();
            scenarios.append(scenario).append(',').append(evaluated.size()).append(',').append(resolved).append(',').append(validated).append(',').append(potential).append(',').append(matrix.stream().filter(m->m.get(5).equals("READY")).count()).append('\n');
            for(var s:evaluated.stream().sorted(Comparator.comparingInt(s->Integer.parseInt(cases.get(s.sourceId()).get(1)))).toList()){var m=cases.get(s.sourceId());simulations.append(scenario).append(',').append(m.get(0)).append(',').append(m.get(1)).append(',').append(s.sourceId()).append(',').append(m.get(3)).append(',').append(m.get(4)).append(',').append(s.sourceValidated()).append(',').append(s.catalogsWouldResolve()).append(',').append(String.join("|",s.pendingCatalogRefs())).append(',').append(String.join("|",s.nonCatalogIssues())).append(',').append(String.join("|",s.sourceIssues())).append(',').append(s.potentialReady()).append(',').append(s.actualStatus()).append(',').append(s.actualStatus().equals("READY")).append('\n');}
        }
        save(out,"simulacion-expedientes.csv",simulations.toString());save(out,"escenarios-resumen.csv",scenarios.toString());
        for(boolean validated:List.of(true,false)){
            String scenario=validated?Scenario.VALIDATED_PRIORITY_REVIEWED.name():Scenario.ALL_LITERALS_REVIEWED.name();
            var subset=new StringBuilder(simulations.toString().split("\n",2)[0]+"\n");
            for(String line:simulations.toString().split("\n"))if(line.startsWith(scenario+",")&&line.split(",",8)[6].equals(Boolean.toString(validated)))subset.append(line).append('\n');
            save(out,validated?"expedientes-prioritarios-30.csv":"expedientes-en-revision-11.csv",subset.toString());
        }
        var needed=new StringBuilder("proposal_ref,catalog,validated_cases,review_cases,source_cells,action,variant_refs\n");var exclusive=new StringBuilder(needed.toString());
        for(var d:decisions){String line=d.proposal().ref()+","+d.proposal().catalog()+","+d.validatedCases()+","+d.reviewCases()+","+coordinates(d.proposal().usages())+","+d.action()+","+String.join("|",d.variantRefs())+"\n";if(d.validatedCases()>0)needed.append(line);else exclusive.append(line);}
        save(out,"prioridad-30-validados.csv",needed.toString());save(out,"exclusivos-11-revision.csv",exclusive.toString());
        var summary=new StringBuilder("# Resumen H2A.10 — Propuestas para aprobar, sin escrituras\n\n| Catálogo | Existentes | Literales | Fórmulas | Necesarios para los 30 | Solo los 11 | Revisión por variantes/fórmula |\n|---|---:|---:|---:|---:|---:|---:|\n");
        var actualCatalogs=new StringBuilder("catalog,existing_count,nullable_fk\n");
        for(String kind:List.of("sucursales","estados","juzgados","tipos_juicio","tipos_garantia","oficiales"))actualCatalogs.append(kind).append(',').append(catalog.rows(kind).size()).append(',').append(kind.equals("sucursales")?false:kind.equals("estados")||nullable.contains(kind)).append('\n');
        for(String kind:List.of("juzgados","tipos_juicio","tipos_garantia","oficiales")){var d=decisions.stream().filter(v->v.proposal().catalog().equals(kind)).toList();summary.append('|').append(kind).append('|').append(catalog.rows(kind).size()).append('|').append(d.stream().filter(v->v.proposal().type()==CellType.STRING).count()).append('|').append(d.stream().filter(v->v.proposal().type()==CellType.FORMULA).count()).append('|').append(d.stream().filter(v->v.validatedCases()>0).count()).append('|').append(d.stream().filter(v->v.validatedCases()==0).count()).append('|').append(d.stream().filter(v->v.action()==Action.REVISION_MANUAL).count()).append("|\n");}
        summary.append("\nLas columnas Necesarios/Solo los 11 particionan las 45 propuestas. Revisión es transversal y no se suma otra vez. Las 43 referencias literales conservan diez pares; no se fusionaron.\n\n");
        long exactLiterals=decisions.stream().filter(d->d.proposal().type()==CellType.STRING).mapToLong(d->rawValues.get(d.proposal().ref()).size()).sum();
        summary.append("Se preservan ").append(exactLiterals).append(" variantes literales exactas por celda: H2A.8 agrupaba espacios de borde. Véase originales-exactos-base64.csv en el directorio privado; las fórmulas no se evaluaron.\n\n");
        for(Action action:Action.values())summary.append("- ").append(action).append(": ").append(decisions.stream().filter(d->d.action()==action).count()).append(" propuestas; sin aprobaciones aplicadas.\n");
        summary.append("\nREADY real: ").append(matrix.stream().filter(m->m.get(5).equals("READY")).count()).append(". Los escenarios no asignan IDs ni eliminan otras decisiones. Véase escenarios-resumen.csv.\n");
        save(out,"resumen-para-conversacion.md",summary.toString());save(out,"catalogos-actuales.csv",actualCatalogs.toString());
        if(!Arrays.equals(bytes,Files.readAllBytes(excel)))throw new IllegalStateException("Origen modificado");
        save(out,"resumen-h2a10.txt","RULE="+HistoricalCatalogReview.VERSION+"\nSOURCE_SHA256="+source+"\nDATABASE_CAPTURED_AT="+catalog.capturedAt()+"\nDATABASE_SNAPSHOT_SHA256="+catalog.originRef()+"\nDRY_RUN=true\nWRITES=0\nPROPOSALS="+decisions.size()+"\nVARIANT_PAIRS="+pairs+"\nAPPROVALS_APPLIED=0\nSIMULATED_DATABASE_IDS=0\nORIGINAL_UNCHANGED=true\n");
        System.out.println("H2A10_REVIEW_COMPLETE=true;PROPOSALS="+decisions.size()+";VARIANT_PAIRS="+pairs+";WRITES=0;APPROVALS_APPLIED=0");
    }
    static List<List<String>> read(Path p)throws Exception{return HistoricalH2a7Reconciliation.read(p);}
    static void save(Path dir,String name,String text)throws Exception{HistoricalH2a6Preview.save(dir,name,text);}
    static List<String> split(String value){return value.isBlank()?List.of():List.of(value.split("\\|"));}
    static boolean isCatalogIssue(String issue){return List.of("juzgados:","tipos_juicio:","tipos_garantia:","oficiales:").stream().anyMatch(issue::startsWith);}
    static String coordinates(List<Usage> usages){return usages.stream().sorted(Comparator.comparingInt(Usage::sheet).thenComparingInt(Usage::row).thenComparing(Usage::cell)).map(u->"H"+u.sheet()+"!"+u.cell()).distinct().collect(java.util.stream.Collectors.joining("|"));}
    static String privateText(String value){String s=value;String leading=value.stripLeading();if(!leading.isEmpty()&&"=+-@\t\r\n".indexOf(leading.charAt(0))>=0)s="'"+s;return "\""+s.replace("\"","\"\"")+"\"";}
    static String md(String value){return value.replace("|","\\|").replace("\r","").replace("\n","<br>");}
    static String reason(Decision d){return switch(d.action()){case CREAR->"Literal sin variante conocida ni registro existente; aprobar nombre antes de crear";case REUTILIZAR->"Candidato existente; aprobar correspondencia antes de reutilizar";case CONSERVAR_NULL->"Ausencia auténtica y campo opcional verificado";case REVISION_MANUAL->d.proposal().type()==CellType.FORMULA?"Fórmula no evaluada; verificar referencia o revisión humana":"Confirmar identidad judicial y variantes antes de crear o reutilizar";};}
}
