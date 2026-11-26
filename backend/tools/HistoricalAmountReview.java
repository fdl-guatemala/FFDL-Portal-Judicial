import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;
import org.apache.poi.xssf.usermodel.*;
import org.apache.poi.ss.usermodel.*;
import com.ffdl.webjudicial.historico.service.HistoricalAmountDiagnostic;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

/** Solo diagnostico: valores originales en archivo privado fuera del repositorio; salida publica seudonima. */
public class HistoricalAmountReview {
    public static void main(String[] args) {
        try{run(args);}catch(Exception e){System.err.println("FINANCIAL_REVIEW_FAILED type="+e.getClass().getSimpleName());System.exit(1);}
    }
    static void run(String[] args)throws Exception {
        if(args.length!=4)throw new IllegalArgumentException();
        Path source=Path.of(args[0]),baseline=Path.of(args[1]),publicOut=Path.of(args[2]),privateOut=Path.of(args[3]);
        Path repo=Path.of("").toAbsolutePath().normalize();
        while(repo!=null&&!Files.exists(repo.resolve(".git")))repo=repo.getParent();
        if(repo==null||privateOut.toAbsolutePath().normalize().startsWith(repo)||Files.exists(privateOut)||Files.exists(publicOut))throw new IllegalArgumentException();
        if(!Files.isDirectory(privateOut.toAbsolutePath().getParent())||Files.size(source)>20*1024*1024)throw new IllegalArgumentException();
        byte[] bytes=Files.readAllBytes(source);
        String snapshot=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var lines=Files.readAllLines(baseline);var header=Arrays.asList(lines.getFirst().split(",",-1));
        var shared=new StringBuilder("snapshot,sheet,row,column,source_id,field,cell_type,value_origin,visual_format,format_ref,classification,difference_half_up,tolerance_2ulp\n");
        var privateCsv=new StringBuilder("snapshot,sheet,row,column,source_id,field,cell_type,value_origin,original_raw,visual_format,displayed_value,comparison_half_up,comparison_half_even,difference_half_up,tolerance_2ulp,classification\n");
        var counts=new TreeMap<String,Integer>();int total=0;
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var formatter=new DataFormatter(Locale.US);
            for(String line:lines.subList(1,lines.size())) {
                String[] f=line.split(",",-1);
                if(!f[header.indexOf("snapshot")].equals(snapshot))throw new IllegalArgumentException();
                if(!f[header.indexOf("kind")].equals("FIELD")||!f[header.indexOf("cause")].equals("AMOUNT_INVALID_PRECISION_OR_RANGE"))continue;
                int sheet=Integer.parseInt(f[header.indexOf("sheet")]),row=Integer.parseInt(f[header.indexOf("row")]),col=Integer.parseInt(f[header.indexOf("column")]);
                String id=f[header.indexOf("source_id")],field=f[header.indexOf("target")];
                Cell c=wb.getSheetAt(sheet-1).getRow(row-1).getCell(col-1);
                // Incidencias originales confirmadas como NUMERIC: rechazar cambios, no evaluar formulas ni caches.
                if(c.getCellType()!=CellType.NUMERIC)throw new IllegalArgumentException();
                String raw=((XSSFCell)c).getRawValue(),format=c.getCellStyle().getDataFormatString();
                var analysis=HistoricalAmountDiagnostic.analyze(raw);
                // Solo exportar formatos estandar reconocidos; un formato personalizado puede contener texto sensible.
                String safeFormat=Set.of("General","#,##0.00","_(* #,##0.00_);_(* \\(#,##0.00\\);_(* \"-\"??_);_(@_)").contains(format)?format:"CUSTOM_REVIEW_PRIVATE_FILE";
                String origin="DIRECT_VALUE";
                csv(shared,snapshot,sheet,row,col,id,field,c.getCellType(),origin,safeFormat,hash(format),analysis.classification(),analysis.difference().toPlainString(),analysis.tolerance().toPlainString());
                csv(privateCsv,snapshot,sheet,row,col,id,field,c.getCellType(),origin,raw,format,formatter.formatCellValue(c),analysis.comparisonAtTwoDecimals(),analysis.original().setScale(2,java.math.RoundingMode.HALF_EVEN),analysis.difference().toPlainString(),analysis.tolerance().toPlainString(),analysis.classification());
                counts.merge(field+"/"+analysis.classification(),1,Integer::sum);counts.merge("CLASS/"+analysis.classification(),1,Integer::sum);total++;
            }
        }
        if(total!=42||!Arrays.equals(bytes,Files.readAllBytes(source)))throw new IllegalStateException();
        // Nunca imprimir contenido privado ni nombres de hojas/personas en stdout.
        Files.writeString(privateOut,privateCsv.toString(),StandardOpenOption.CREATE_NEW);
        Files.createDirectories(publicOut);
        Files.writeString(publicOut.resolve("incidencias.csv"),shared.toString(),StandardOpenOption.CREATE_NEW);
        var summary=new StringBuilder("MODE=DIAGNOSTIC_ONLY\nAUTOMATIC_CONVERSIONS=0\nORIGINAL_UNCHANGED=true\nTOTAL=42\n");
        counts.forEach((k,v)->summary.append(k).append('=').append(v).append('\n'));
        Files.writeString(publicOut.resolve("resumen.txt"),summary.toString(),StandardOpenOption.CREATE_NEW);
        System.out.print(summary);
    }
    static void csv(StringBuilder out,Object... values) {
        for(int i=0;i<values.length;i++){if(i>0)out.append(',');out.append('"').append(String.valueOf(values[i]).replace("\"","\"\"")).append('"');}out.append('\n');
    }
}
