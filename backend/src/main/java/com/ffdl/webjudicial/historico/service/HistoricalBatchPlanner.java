package com.ffdl.webjudicial.historico.service;

import java.io.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalFinancialReport.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.originKey;

/** H2A. Reconstruye H1.2 desde los bytes: no acepta un reporte alterado como autorización.
 * No depende de JPA, JDBC, servicios de escritura, evaluadores de fórmulas ni autenticación HTTP.
 */
public final class HistoricalBatchPlanner {
    public static final String RULE_VERSION="H2A.9-1";
    private final HistoricalWorkbookReader reader;
    private final HistoricalMigrationPlanner h12;
    public HistoricalBatchPlanner(HistoricalWorkbookReader reader,HistoricalMigrationPlanner h12) {
        this.reader=reader;this.h12=h12;
    }
    public record Preview(HistoricalPlanReport h12,HistoricalBatchReport batch) {}
    private record Spec(String header,String target,String type,int max) {}
    private static final List<Spec> SPECS=List.of(
        new Spec("fechadetrasaladoajuridico","casos.fecha_traslado_juridico","DATE",0),
        new Spec("noasistenciafinanciera","casos.no_asistencia_financiera","ID",50),
        new Spec("tipodegarantia","casos.tipo_garantia_id","CATALOG",0),
        new Spec("juzgado","casos.juzgado_id","CATALOG",0),
        new Spec("nodeexpediente","casos.no_expediente","ID",50),
        new Spec("nodeproceso","casos.no_proceso","ID",50),
        new Spec("oficial","casos.oficial_id","CATALOG",0),
        new Spec("tipodejuicio","casos.tipo_juicio_id","CATALOG",0),
        new Spec("demandados","demandados.nombre","DEBTORS",150),
        new Spec("montoendemanda","demandados.monto_demanda","DERIVED",0),
        new Spec("capital","demandados.capital","MONEY",0),
        new Spec("gastosadminitrativos","demandados.gastos_administrativos","MONEY",0),
        new Spec("mora","demandados.mora","HISTORICAL_MORA",0),
        new Spec("saldosegunelsistema","demandados.saldo_sistema","MONEY",0),
        new Spec("gastosdecobranza","demandados.gastos_cobranza","MONEY",0),
        new Spec("costasprocesales","demandados.costas_procesales","MONEY",0),
        new Spec("edictos","demandados.edictos","MONEY",0),
        new Spec("totaacobrar","NONE.total_a_cobrar","DERIVED",0),
        new Spec("fechadepresentaciondelademanda","casos.fecha_presentacion_demanda","DATE",0),
        new Spec("demandapresentada","casos.demanda_presentada","BOOL",0),
        new Spec("conlugar","casos.con_lugar","BOOL",0),
        new Spec("oficiosentregadosporjuzgado","casos.oficios_entregados_juzgado","BOOL",0),
        new Spec("oficiosdebancospresentado","casos.oficios_bancos_presentados","BOOL",0),
        new Spec("oficiodesalariopresentado","casos.oficio_salario_presentado","BOOL",0),
        new Spec("cancelado","casos.cancelado","BOOL",0),
        new Spec("transaccion","casos.transaccion","BOOL",0),
        new Spec("desistido","casos.desistido","BOOL",0));

    public Preview preview(byte[] bytes,String namespace,String corrections,BranchCatalog catalog,Inventory inventory,
                           Ledger ledger,String responsibleRef,Instant plannedAt) {
        return preview(bytes,namespace,corrections,catalog,inventory,ledger,responsibleRef,plannedAt,HistoricalEligibilityInputs.unavailable());
    }
    public Preview preview(byte[] bytes,String namespace,String corrections,BranchCatalog catalog,Inventory inventory,
                           Ledger ledger,String responsibleRef,Instant plannedAt,HistoricalEligibilityInputs eligibilityInputs) {
        Objects.requireNonNull(eligibilityInputs);
        requireHash(responsibleRef);Objects.requireNonNull(plannedAt);
        var plan=h12.plan(bytes,namespace,corrections,catalog,inventory);
        var changes=new ArrayList<Change>();var fields=new ArrayList<Field>();var historicalNumbers=new HashMap<String,Integer>();
        var moraDecisions=new ArrayList<Mora>();var totalDecisions=new ArrayList<TotalCheck>();
        var componentDecisions=new ArrayList<Component>();var actionPlan=HistoricalActionReport.empty();
        var feasibility=new ArrayList<HistoricalFeasibilityReport.CaseAssessment>();
        var distributions=new ArrayList<HistoricalDistributionReport.CaseDistribution>();
        var eligibility=new ArrayList<HistoricalEligibilityReport.Assessment>();
        String ledgerRef=ledger==null?"NONE":ledger.fingerprint();
        String batchId=hash(RULE_VERSION+"\0"+plan.planId()+"\0"+ledgerRef+"\0"+responsibleRef+"\0"+eligibilityInputs.fingerprint());
        var receipts=new HashMap<String,Receipt>();
        if(ledger!=null)ledger.receipts().forEach(r->receipts.put(r.originKey(),r));
        if(plan.reconciliation().cases().isEmpty()) {
            String source=hash("H2A-file\0"+plan.snapshot());
            changes.add(new Change(originKey(plan.namespaceRef(),Kind.ARCHIVO,source),source,new Location(0,0),Kind.ARCHIVO,
                    null,plan.snapshot(),State.BLOCKED,List.of("NO_RECOGNIZED_CASES")));
        } else try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            actionPlan=new HistoricalActionPlanner(reader).plan(wb,namespace,plan,catalog,responsibleRef);
            for(var c:plan.reconciliation().cases()) {
                Sheet sheet=wb.getSheetAt(c.location().sheet()-1);Row row=sheet.getRow(c.location().row()-1);
                var header=reader.findHeader(sheet,Set.of("correlativo","expediente","branch","latest"),new ArrayList<>(),c.location().sheet()-1);
                Integer original=HistoricalEvidence.positive(reader.identifier(row.getCell(header.columns().get("correlativo"))));
                if(original!=null)historicalNumbers.put(c.sourceId(),original);
                var columns=new HashMap<String,Integer>();var duplicates=new HashSet<String>();
                for(Cell cell:sheet.getRow(header.row())) {
                    String label=alias(reader.normalize(reader.text(cell)));
                    if(columns.putIfAbsent(label,cell.getColumnIndex())!=null)duplicates.add(label);
                }
                Integer moraColumn=columns.get("mora");
                var mora=new HistoricalMoraNormalizer().read(c.sourceId(),c.location(),moraColumn==null?0:moraColumn+1,
                        moraColumn==null?null:row.getCell(moraColumn),duplicates.contains("mora"));
                moraDecisions.add(mora);
                var rowComponents=new HashMap<String,Component>();
                for(var spec:SPECS)if(Set.of("demandados.capital","demandados.gastos_administrativos").contains(spec.target())&&columns.containsKey(spec.header())&&!duplicates.contains(spec.header())) {
                    int column=columns.get(spec.header());
                    var component=new HistoricalComponentNormalizer().inspect(c.sourceId(),c.location(),column+1,spec.target(),row.getCell(column));
                    if(component!=null){componentDecisions.add(component);rowComponents.put(spec.target(),component);}
                }
                var totalCheck=new HistoricalMoraTotalReview().inspectForDistribution(row,columns,duplicates,mora,rowComponents);
                totalDecisions.add(totalCheck);
                for(var spec:SPECS)fields.add(validate(c.sourceId(),c.location(),row,columns,duplicates,spec,wb.isDate1904(),mora,rowComponents));
                if(totalCheck.state()==TotalState.CHANGED_REVIEW||totalCheck.state()==TotalState.RETAINED_REVIEW||totalCheck.state()==TotalState.UNVERIFIED_REVIEW)
                    fields.add(new Field(c.sourceId(),c.location(),totalCheck.column(),"NONE.mora_total_diagnostic",FieldState.REVIEW,totalCheck.cause(),null));
                String key=originKey(plan.namespaceRef(),Kind.CASO,c.sourceId());
                var distribution=new HistoricalDistributionPlanner(reader).plan(wb,c.sourceId(),c.location(),row,columns,duplicates,mora,rowComponents,totalCheck,actionPlan);
                distributions.add(distribution);
                for(var amount:distribution.components())if(amount.inferredFromEmpty()) {
                    for(int f=0;f<fields.size();f++) {
                        var prior=fields.get(f);
                        if(prior.sourceId().equals(c.sourceId())&&prior.target().equals("demandados.edictos"))
                            fields.set(f,new Field(prior.sourceId(),prior.location(),prior.column(),prior.target(),FieldState.VALID,amount.cause(),hash("H2A-field\0demandados.edictos\0"+amount.normalized().toPlainString())));
                    }
                }
                // La regla igualitaria aprobada sustituye la necesidad de atribucion externa de bases.
                // Solo para integrantes confirmados y componentes con origen validado; no para ausencias.
                if(distribution.parties().state().equals("CONFIRMED")) {
                    for(int f=0;f<fields.size();f++) {
                        var prior=fields.get(f);
                        if(prior.sourceId().equals(c.sourceId())&&prior.target().equals("demandados.nombre"))
                            fields.set(f,new Field(prior.sourceId(),prior.location(),prior.column(),prior.target(),FieldState.VALID,"APPROVED_LITERAL_MEMBER_LIST",distribution.parties().evidenceDigest()));
                    }
                    var targets=Map.of("capital","demandados.capital","administrativos","demandados.gastos_administrativos","mora","demandados.mora",
                            "cobranza","demandados.gastos_cobranza","costas","demandados.costas_procesales","edictos","demandados.edictos");
                    for(var amount:distribution.components()) {
                        String target=targets.get(amount.component());if(target==null)continue;
                        for(int f=0;f<fields.size();f++) {
                            var prior=fields.get(f);
                            if(prior.sourceId().equals(c.sourceId())&&prior.target().equals(target)&&prior.state()!=FieldState.BLOCKED)
                                fields.set(f,new Field(prior.sourceId(),prior.location(),prior.column(),prior.target(),FieldState.VALID,amount.inferredFromEmpty()?amount.cause():"APPROVED_EQUAL_CASE_COMPONENT_DRY_RUN",hash("H2A-field\0"+target+"\0"+amount.normalized().toPlainString())));
                        }
                    }
                }
                var assessment=new HistoricalFeasibilityPlanner(reader).assess(c.sourceId(),c.location(),key,row,columns,duplicates,fields,wb.isDate1904());
                if(distribution.parties().state().equals("CONFIRMED"))assessment=new HistoricalFeasibilityReport.CaseAssessment(
                        assessment.sourceId(),assessment.location(),assessment.caseOriginKey(),null,assessment.idGeneration(),assessment.credit(),assessment.historicalUpdated(),
                        "CONFIRMED_LITERAL_MEMBERSHIP_EQUAL_DISTRIBUTION",distribution.parties().members().size(),assessment.personIdGeneration(),assessment.groupState(),
                        assessment.availableCaseBases(),assessment.sourceBaseProblems(),distribution.causes().stream().filter(v->v.startsWith("COMPLETE_")||v.contains(":")).toList(),
                        !distribution.balances().isEmpty()&&distribution.balances().stream().allMatch(b->b.total()!=null));
                feasibility.add(assessment);
                var updated=assessment.historicalUpdated();
                fields.add(new Field(c.sourceId(),c.location(),columns.getOrDefault("fechadeactualizacion",-1)+1,"PROVENANCE.historical_updated_date",
                        updated.state().equals("REVIEW")?FieldState.REVIEW:updated.value()==null?FieldState.ABSENT:FieldState.VALID,
                        updated.cause(),updated.value()==null?null:hash(updated.value().toString())));
                // La huella del origen no incluye decisiones dependientes de ocupación. Tras una
                // importación el inventario cambia: eso no convierte un reintento idéntico en contenido nuevo.
                String branchRef=plan.numbers().stream().filter(n->n.sourceId().equals(c.sourceId()))
                        .map(n->Objects.toString(n.branchRef(),"UNRESOLVED")).findFirst().orElse("UNRESOLVED");
                String digest=hash(RULE_VERSION+"\0"+rowDigest(row)+"\0"+branchRef+"\0"+eligibilityInputs.payloadFingerprint(c.sourceId()));
                var causes=new TreeSet<String>();causes.addAll(distribution.causes());
                causes.add("EXPLICIT_ESTADO_TRANSACCION_ARCHIVADO_POLICY_REQUIRED");
                if(ledger==null)causes.add("IDEMPOTENCY_INVENTORY_MISSING");
                var n=plan.numbers().stream().filter(v->v.sourceId().equals(c.sourceId())).findFirst();
                boolean blocked=n.isEmpty()||n.get().state().equals("CONFLICT");
                if(n.isEmpty()||!Set.of("PRESERVED","PROPOSED").contains(n.get().state()))causes.add("CORRELATIVE_UNRESOLVED");
                if(n.isEmpty()||!n.get().inventoryCovered())causes.add("BRANCH_OCCUPANCY_UNVERIFIED");
                for(var f:fields)if(f.sourceId().equals(c.sourceId())&&(f.state()==FieldState.REVIEW||f.state()==FieldState.BLOCKED)) {
                    causes.add(f.cause());if(f.state()==FieldState.BLOCKED)blocked=true;
                }
                for(var i:plan.reconciliation().incidents())if(i.location().equals(c.location())&&i.severity()==HistoricalReport.Severity.ERROR) {
                    // H1.2 sustituye la incidencia genérica por una decisión específica del correlativo/fórmula.
                    if(!i.cause().equals("IDENTIFIER_TYPE_AMBIGUOUS"))causes.add("H1_"+i.cause());
                }
                if(plan.formulas().stream().anyMatch(f->f.sourceId().equals(c.sourceId())&&!f.state().equals("RECOVERED_DRY_RUN")))causes.add("EXPEDIENTE_FORMULA_REQUIRES_REVIEW");
                var evaluated=new HistoricalEligibilityPlanner(reader).assess(plan,c.sourceId(),c.location(),row,columns,duplicates,distribution,assessment,fields,actionPlan,inventory,ledger,responsibleRef,eligibilityInputs);
                eligibility.add(evaluated);
                State eligibleState=switch(evaluated.status()) {
                    case READY->State.READY;
                    case BLOCKED_TECHNICAL->State.BLOCKED;
                    case REVIEW_SOURCE,VALIDATED_PENDING_PERSISTENCE->State.REVIEW;
                };
                // Los campos originales siguen en fields; las reservas globales no sustituyen
                // la evaluacion individual. READY conserva el guard DRY-RUN independiente.
                var caseCauses=new TreeSet<>(evaluated.reasons());
                if(blocked){eligibleState=State.BLOCKED;caseCauses.addAll(causes);}
                add(changes,receipts,plan,key,c.sourceId(),c.location(),Kind.CASO,null,digest,eligibleState,caseCauses);
                String debtor=originKey(plan.namespaceRef(),Kind.DEMANDADOS,c.sourceId());
                add(changes,receipts,plan,debtor,c.sourceId(),c.location(),Kind.DEMANDADOS,key,hash(RULE_VERSION+"\0DEBTORS\0"+rowDigest(row)+"\0"+eligibilityInputs.payloadFingerprint(c.sourceId())),
                        eligibleState,caseCauses);
            }
            for(var a:actionPlan.actions()) {
                String parent=a.caseSourceId()==null?null:originKey(plan.namespaceRef(),Kind.CASO,a.caseSourceId());
                Row row=wb.getSheetAt(a.location().sheet()-1).getRow(a.location().row()-1);
                State state=a.state()==HistoricalActionReport.State.OMITTED?State.OMITTED:State.REVIEW;
                if(a.state()==HistoricalActionReport.State.ASSOCIATED&&eligibility.stream().anyMatch(c->c.sourceId().equals(a.caseSourceId())&&c.status()==HistoricalEligibilityReport.Status.READY))state=State.READY;
                add(changes,receipts,plan,originKey(plan.namespaceRef(),Kind.ACTUACION,a.sourceId()),a.sourceId(),a.location(),Kind.ACTUACION,
                        parent,a.contentDigest(),state,Set.of(a.cause()));
            }
        }catch(IOException e){throw new IllegalArgumentException("No se pudo preparar el libro historico");}
        for(var s:actionPlan.sheets())if(s.caseSourceId()==null)
            changes.add(new Change(originKey(plan.namespaceRef(),Kind.FICHA,s.sourceId()),s.sourceId(),s.location(),Kind.FICHA,
                    null,hash(s.sourceId()+plan.snapshot()),State.REVIEW,List.of("ASSOCIATION_REQUIRES_REVIEW")));
        var locks=plan.numbers().stream().filter(n->n.branchRef()!=null).map(n->n.branchRef()).distinct().sorted()
                .map(ref->{
                    String intent=null;
                    try {intent=HistoricalNumberingIntent.prepare(ref,plan.numbers(),historicalNumbers,inventory).digest();}
                    catch(IllegalArgumentException e){ /* Incompatible: no se prepara una reserva parcial. */ }
                    return new BranchLock(ref,plan.inventorySnapshot(),plan.numbers().stream().filter(n->ref.equals(n.branchRef()))
                        .map(n->originKey(plan.namespaceRef(),Kind.CASO,n.sourceId())).sorted().toList(),intent,intent!=null);
                }).toList();
        changes.sort(Comparator.comparing(Change::originKey));
        return new Preview(plan,new HistoricalBatchReport(batchId,plan.snapshot(),plan.planId(),ledgerRef,responsibleRef,plannedAt,changes,fields,locks,
                new HistoricalFinancialReport(moraDecisions,totalDecisions,componentDecisions),actionPlan,new HistoricalFeasibilityReport(feasibility),new HistoricalDistributionReport(distributions),new HistoricalEligibilityReport(eligibility)));
    }
    private void add(List<Change> out,Map<String,Receipt> ledger,HistoricalPlanReport plan,String key,String source,Location loc,
                     Kind kind,String parent,String digest,State state,Collection<String> causes) {
        var old=ledger.get(key);
        if(old!=null) {
            boolean same=old.sourceSnapshot().equals(plan.snapshot())&&old.contentDigest().equals(digest);
            state=same?State.ALREADY_IMPORTED:State.BLOCKED;
            causes=List.of(same?"ORIGIN_ALREADY_COMMITTED":"ORIGIN_CHANGED_REQUIRES_REVIEW");
        }
        out.add(new Change(key,source,loc,kind,parent,digest,state,causes.stream().sorted().toList()));
    }
    private Field validate(String source,Location loc,Row row,Map<String,Integer> cols,Set<String> duplicates,Spec spec,boolean date1904,Mora mora,Map<String,Component> components) {
        Integer col=cols.get(spec.header());Cell cell=col==null?null:row.getCell(col);
        if(spec.type().equals("HISTORICAL_MORA"))return new Field(source,loc,col==null?0:col+1,spec.target(),switch(mora.state()) {
            case ABSENT->FieldState.ABSENT;case REJECTED->FieldState.BLOCKED;case REVIEW,NORMALIZED->FieldState.REVIEW;
        },mora.state()==MoraState.NORMALIZED?"NORMALIZED_MORA_INDIVIDUAL_OWNERSHIP_UNVERIFIED":mora.cause(),mora.normalizedDigest());
        var component=components.get(spec.target());
        if(component!=null&&component.accepted())return new Field(source,loc,col+1,spec.target(),FieldState.REVIEW,
                "REPRESENTATION_ACCEPTED_INDIVIDUAL_OWNERSHIP_UNVERIFIED",component.normalizedDigest());
        FieldState state=FieldState.VALID;String cause="DIRECT_CANDIDATE_NOT_APPROVED",value=null;
        if(spec.type().equals("BOOL")&&Set.of("casos.demanda_presentada","casos.cancelado","casos.transaccion").contains(spec.target())) {
            var mark=new HistoricalApprovedRules().mark(spec.target().substring(6),cell,col!=null&&!duplicates.contains(spec.header()));
            return new Field(source,loc,col==null?0:col+1,spec.target(),mark.value()==null?FieldState.REVIEW:FieldState.VALID,mark.cause(),mark.value()==null?null:hash("H2A-field\0"+spec.target()+"\0"+mark.value()));
        }
        if(duplicates.contains(spec.header())){state=FieldState.BLOCKED;cause="DUPLICATE_HEADER";}
        else if(reader.blank(cell)) {
            boolean required=spec.type().equals("REQUIRED_DATE")||spec.type().equals("BOOL");
            state=required?FieldState.REVIEW:FieldState.ABSENT;cause=required?"REQUIRED_VALUE_MISSING":"ABSENT_NOT_ZERO";
        } else if(cell.getCellType()==CellType.FORMULA){state=FieldState.REVIEW;cause="FORMULA_NOT_EVALUATED";}
        else switch(spec.type()) {
            case "DATE","REQUIRED_DATE" -> {
                var date=reader.parseDate(cell,date1904);if(date==null){state=FieldState.BLOCKED;cause="DATE_INVALID_OR_AMBIGUOUS";}else value=date.toString();
            }
            case "ID" -> {value=reader.identifier(cell);if(value.isEmpty()||value.length()>spec.max()){state=FieldState.BLOCKED;cause="IDENTIFIER_INVALID_OR_TOO_LONG";}}
            case "MONEY" -> {
                BigDecimal amount=money(cell);
                if(amount==null){state=FieldState.BLOCKED;cause="AMOUNT_INVALID_PRECISION_OR_RANGE";}
                else {value=amount.toPlainString();state=FieldState.REVIEW;cause="INDIVIDUAL_FINANCIAL_OWNERSHIP_UNVERIFIED";}
            }
            case "BOOL" -> {
                if(cell.getCellType()==CellType.BOOLEAN)value=Boolean.toString(cell.getBooleanCellValue());
                else {String v=reader.normalize(reader.text(cell));if(Set.of("si","v","true").contains(v))value="true";else if(Set.of("no","f","false").contains(v))value="false";}
                if(value==null){state=FieldState.REVIEW;cause="BOOLEAN_UNVERIFIED";}
            }
            case "CATALOG" -> {state=FieldState.REVIEW;cause="CATALOG_ID_MAPPING_REQUIRED";}
            case "DEBTORS" -> {state=FieldState.REVIEW;cause="DEBTOR_CARDINALITY_AND_IDENTITY_UNVERIFIED";}
            case "DERIVED" -> {state=FieldState.REVIEW;cause="NO_RECALCULATION_OR_DIRECT_WRITE_ALLOWED";}
            default -> throw new IllegalStateException("Tipo desconocido");
        }
        return new Field(source,loc,col==null?0:col+1,spec.target(),state,cause,value==null?null:hash("H2A-field\0"+spec.target()+"\0"+value));
    }
    private BigDecimal money(Cell c) {
        try {
            String raw;
            if(c.getCellType()==CellType.NUMERIC&&!DateUtil.isCellDateFormatted(c))raw=((XSSFCell)c).getRawValue();
            else if(c.getCellType()==CellType.STRING) {
                raw=c.getStringCellValue().strip();
                if(!raw.matches("[+]?[0-9]+([.,][0-9]{1,2})?"))return null;
                raw=raw.replace(',','.');
            }else return null;
            var n=new BigDecimal(raw).stripTrailingZeros();
            if(n.signum()<0||n.scale()>2||n.compareTo(new BigDecimal("9999999999.99"))>0)return null;
            return n;
        }catch(NumberFormatException e){return null;}
    }
    private String rowDigest(Row row) {
        var out=new StringBuilder();if(row!=null)for(Cell c:row) {
            String value=switch(c.getCellType()) {
                case STRING->c.getStringCellValue();case NUMERIC->((XSSFCell)c).getRawValue();
                case FORMULA->c.getCellFormula();case BOOLEAN->Boolean.toString(c.getBooleanCellValue());default->"";
            };
            out.append(c.getColumnIndex()).append(':').append(c.getCellType()).append(':').append(value.length()).append(':').append(value)
                    .append(':').append(c.getCellStyle().getDataFormatString()).append(';');
        }
        return hash(out.toString());
    }
    private String alias(String label) {
        return switch(label) {
            case "fechadetrasladoajuridico","fechadetrasladojuridico"->"fechadetrasaladoajuridico";
            case "gastosadministrativos"->"gastosadminitrativos";
            case "totalacobrar"->"totaacobrar";
            case "noexpediente"->"nodeexpediente";case "noproceso"->"nodeproceso";default->label;
        };
    }
}
