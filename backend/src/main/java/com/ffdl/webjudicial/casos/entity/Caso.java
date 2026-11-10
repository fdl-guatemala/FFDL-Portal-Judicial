package com.ffdl.webjudicial.casos.entity;

import com.ffdl.webjudicial.estados.entity.Estado;
import com.ffdl.webjudicial.grupos.entity.Grupo;
import com.ffdl.webjudicial.oficiales.entity.Oficial;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia;
import com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "casos",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_caso_sucursal_correlativo", columnNames = {"sucursal_id", "correlativo"}),
                @UniqueConstraint(name = "uq_casos_grupo", columnNames = "grupo_id")
        }
)
public class Caso {
    @Version
    @Column(nullable = false)
    private Long version;

    public Long getVersion() { return version; }
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sucursal_id", nullable = false)
    private Sucursal sucursal;

    @Column(nullable = false)
    private Integer correlativo;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grupo_id", unique = true)
    private Grupo grupo;

    @Column(name = "no_asistencia_financiera", length = 50)
    private String noAsistenciaFinanciera;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tipo_garantia_id")
    private TipoGarantia tipoGarantia;

    @Column(name = "fecha_traslado_juridico", nullable = false)
    private LocalDate fechaTrasladoJuridico;

    @Column(length = 150)
    private String juzgado;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "juzgado_id")
    private com.ffdl.webjudicial.juzgados.entity.Juzgado juzgadoCatalogo;

    @Column(name = "no_proceso", length = 50)
    private String noProceso;

    @Column(nullable = false)
    private boolean transaccion;

    public com.ffdl.webjudicial.juzgados.entity.Juzgado getJuzgadoCatalogo() { return juzgadoCatalogo; }
    public void setJuzgadoCatalogo(com.ffdl.webjudicial.juzgados.entity.Juzgado valor) { juzgadoCatalogo=valor; }
    public String getNoProceso() { return noProceso; }
    public void setNoProceso(String valor) { noProceso=valor; }
    public boolean isTransaccion() { return transaccion; }
    public void setTransaccion(boolean valor) { transaccion=valor; }

    @Column(name = "no_expediente", length = 50)
    private String noExpediente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "oficial_id")
    private Oficial oficial;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tipo_juicio_id")
    private TipoJuicio tipoJuicio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "estado_id")
    private Estado estado;

    @Column(name = "fecha_presentacion_demanda")
    private LocalDate fechaPresentacionDemanda;

    @Column(name = "demanda_presentada", nullable = false)
    private boolean demandaPresentada = true;

    @Column(name = "con_lugar", nullable = false)
    private boolean conLugar;

    @Column(name = "oficios_entregados_juzgado", nullable = false)
    private boolean oficiosEntregadosJuzgado;

    @Column(name = "oficios_bancos_presentados", nullable = false)
    private boolean oficiosBancosPresentados;

    @Column(name = "oficio_salario_presentado", nullable = false)
    private boolean oficioSalarioPresentado;

    @Column(nullable = false)
    private boolean cancelado;

    @Column(nullable = false)
    private boolean desistido;

    @Column(nullable = false)
    private boolean archivado;

    @UpdateTimestamp
    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    protected Caso() {}

    public Caso(Sucursal sucursal, Integer correlativo, LocalDate fechaTrasladoJuridico) {
        this.sucursal = sucursal;
        this.correlativo = correlativo;
        this.fechaTrasladoJuridico = fechaTrasladoJuridico;
    }

    public Integer getId() { return id; }
    public Sucursal getSucursal() { return sucursal; }
    public void setSucursal(Sucursal sucursal) { this.sucursal = sucursal; }
    public Integer getCorrelativo() { return correlativo; }
    public void setCorrelativo(Integer correlativo) { this.correlativo = correlativo; }
    public Grupo getGrupo() { return grupo; }
    public void setGrupo(Grupo grupo) { this.grupo = grupo; }
    public String getNoAsistenciaFinanciera() { return noAsistenciaFinanciera; }
    public void setNoAsistenciaFinanciera(String noAsistenciaFinanciera) { this.noAsistenciaFinanciera = noAsistenciaFinanciera; }
    public TipoGarantia getTipoGarantia() { return tipoGarantia; }
    public void setTipoGarantia(TipoGarantia tipoGarantia) { this.tipoGarantia = tipoGarantia; }
    public LocalDate getFechaTrasladoJuridico() { return fechaTrasladoJuridico; }
    public void setFechaTrasladoJuridico(LocalDate fechaTrasladoJuridico) { this.fechaTrasladoJuridico = fechaTrasladoJuridico; }
    public String getJuzgado() { return juzgado; }
    public void setJuzgado(String juzgado) { this.juzgado = juzgado; }
    public String getNoExpediente() { return noExpediente; }
    public void setNoExpediente(String noExpediente) { this.noExpediente = noExpediente; }
    public Oficial getOficial() { return oficial; }
    public void setOficial(Oficial oficial) { this.oficial = oficial; }
    public TipoJuicio getTipoJuicio() { return tipoJuicio; }
    public void setTipoJuicio(TipoJuicio tipoJuicio) { this.tipoJuicio = tipoJuicio; }
    public Estado getEstado() { return estado; }
    public void setEstado(Estado estado) { this.estado = estado; }
    public LocalDate getFechaPresentacionDemanda() { return fechaPresentacionDemanda; }
    public void setFechaPresentacionDemanda(LocalDate fechaPresentacionDemanda) { this.fechaPresentacionDemanda = fechaPresentacionDemanda; }
    public boolean isDemandaPresentada() { return demandaPresentada; }
    public void setDemandaPresentada(boolean demandaPresentada) { this.demandaPresentada = demandaPresentada; }
    public boolean isConLugar() { return conLugar; }
    public void setConLugar(boolean conLugar) { this.conLugar = conLugar; }
    public boolean isOficiosEntregadosJuzgado() { return oficiosEntregadosJuzgado; }
    public void setOficiosEntregadosJuzgado(boolean oficiosEntregadosJuzgado) { this.oficiosEntregadosJuzgado = oficiosEntregadosJuzgado; }
    public boolean isOficiosBancosPresentados() { return oficiosBancosPresentados; }
    public void setOficiosBancosPresentados(boolean oficiosBancosPresentados) { this.oficiosBancosPresentados = oficiosBancosPresentados; }
    public boolean isOficioSalarioPresentado() { return oficioSalarioPresentado; }
    public void setOficioSalarioPresentado(boolean oficioSalarioPresentado) { this.oficioSalarioPresentado = oficioSalarioPresentado; }
    public boolean isCancelado() { return cancelado; }
    public void setCancelado(boolean cancelado) { this.cancelado = cancelado; }
    public boolean isDesistido() { return desistido; }
    public void setDesistido(boolean desistido) { this.desistido = desistido; }
    public boolean isArchivado() { return archivado; }
    public void setArchivado(boolean archivado) { this.archivado = archivado; }
    public LocalDateTime getActualizadoEn() { return actualizadoEn; }
}
