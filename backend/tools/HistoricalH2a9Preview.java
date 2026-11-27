package com.ffdl.webjudicial.historico.service;

import java.nio.file.*;
import java.util.*;

/** H2A.9: adapta el informe H2A.8 al contrato nullable verificado, sin escrituras. */
public class HistoricalH2a9Preview {
    public static void main(String[]args){try{run(args);}catch(Exception e){System.err.println("H2A9_FAILED type="+e.getClass().getSimpleName());System.exit(1);}}
    static void run(String[]args)throws Exception {
        if(args.length!=4)throw new IllegalArgumentException();
        var db=tools.jackson.databind.json.JsonMapper.builder().build().readTree(Files.readAllBytes(Path.of(args[1])));
        var nullable=new TreeSet<String>();
        for(var c:db.path("schema"))if(c.path("table").asString().equals("casos")&&c.path("nullable").asString().equals("YES")&&c.path("default").isNull())nullable.add(c.path("column").asString());
        if(!nullable.containsAll(Set.of("cancelado","transaccion","estado_id")))throw new IllegalArgumentException("Contrato nullable no verificado");
        HistoricalH2a8Preview.run(args); // Valida destino, antiguedad, archivo, orígenes y DRY-RUN.
        Path out=Path.of(args[2]);
        var rows=HistoricalH2a7Reconciliation.read(out.resolve("matriz-h2a8.csv"));
        var matrix=new StringBuilder(Files.readAllLines(out.resolve("matriz-h2a8.csv")).getFirst()+"\n");
        for(var original:rows){var row=new ArrayList<>(original);row.set(9,"UNKNOWN_NULL_SUPPORTED_NOT_A_FICTITIOUS_STATE");row.set(10,"THREE_VALUES_SUPPORTED_ORIGINALS_PRESERVED");matrix.append(String.join(",",row)).append('\n');}
        HistoricalH2a6Preview.save(out,"matriz-h2a9.csv",matrix.toString());
        HistoricalH2a6Preview.save(out,"contrato-nullable-verificado.csv","table,column,nullable,default\ncasos,cancelado,true,NONE\ncasos,transaccion,true,NONE\ncasos,estado_id,true,NONE\n");
        String summary="RULE="+HistoricalBatchPlanner.RULE_VERSION+"\nDRY_RUN=true\nWRITES=0\nNULL_CONTRACT_CURRENT_VERIFIED=true\n"+Files.readString(out.resolve("resumen.txt"));
        HistoricalH2a6Preview.save(out,"resumen-h2a9.txt",summary);
        System.out.println("H2A9_NULL_COMPATIBILITY_VERIFIED=true;WRITES=0");
    }
}
