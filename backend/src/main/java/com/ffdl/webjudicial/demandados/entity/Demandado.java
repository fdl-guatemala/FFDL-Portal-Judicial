package com.ffdl.webjudicial.demandados.entity;

import com.ffdl.webjudicial.casos.entity.Caso;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "demandados")
public class Demandado {
    @Version
    @Column(nullable = false)
    private Long version;

    public Long getVersion() { return version; }
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "caso_id", nullable = false)
    private Integer casoId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "caso_id", insertable = false, updatable = false)
    private Caso caso;

    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(name = "monto_demanda", precision = 12, scale = 2)
    private BigDecimal montoDemanda;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal capital = BigDecimal.ZERO;

    @Column(name = "gastos_administrativos", nullable = false, precision = 12, scale = 2)
    private BigDecimal gastosAdministrativos = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal mora = BigDecimal.ZERO;

    @Column(name = "saldo_sistema", precision = 12, scale = 2)
    private BigDecimal saldoSistema;

    @Column(name = "gastos_cobranza", nullable = false, precision = 12, scale = 2)
    private BigDecimal gastosCobranza = BigDecimal.ZERO;

    @Column(name = "costas_procesales", nullable = false, precision = 12, scale = 2)
    private BigDecimal costasProcesales = new BigDecimal("500.00");

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal edictos = BigDecimal.ZERO;

    @Column(name = "origen_datos", length = 30)
    private String origenDatos;

    @Column(name = "referencia_origen", length = 150)
    private String referenciaOrigen;

    protected Demandado() {}

    public Demandado(Integer casoId, String nombre) {
        this.casoId = casoId;
        this.nombre = nombre;
    }

    public Integer getId() { return id; }
    public Integer getCasoId() { return casoId; }
    public void setCasoId(Integer casoId) { this.casoId = casoId; }
    public Caso getCaso() { return caso; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public BigDecimal getMontoDemanda() { return montoDemanda; }
    public void setMontoDemanda(BigDecimal montoDemanda) { this.montoDemanda = montoDemanda; }
    public BigDecimal getCapital() { return capital; }
    public void setCapital(BigDecimal capital) { this.capital = capital; }
    public BigDecimal getGastosAdministrativos() { return gastosAdministrativos; }
    public void setGastosAdministrativos(BigDecimal gastosAdministrativos) { this.gastosAdministrativos = gastosAdministrativos; }
    public BigDecimal getMora() { return mora; }
    public void setMora(BigDecimal mora) { this.mora = mora; }
    public BigDecimal getSaldoSistema() { return saldoSistema; }
    public void setSaldoSistema(BigDecimal saldoSistema) { this.saldoSistema = saldoSistema; }
    public BigDecimal getGastosCobranza() { return gastosCobranza; }
    public void setGastosCobranza(BigDecimal gastosCobranza) { this.gastosCobranza = gastosCobranza; }
    public BigDecimal getCostasProcesales() { return costasProcesales; }
    public void setCostasProcesales(BigDecimal costasProcesales) { this.costasProcesales = costasProcesales; }
    public BigDecimal getEdictos() { return edictos; }
    public void setEdictos(BigDecimal edictos) { this.edictos = edictos; }
    public String getOrigenDatos() { return origenDatos; }
    public void setOrigenDatos(String origenDatos) { this.origenDatos = origenDatos; }
    public String getReferenciaOrigen() { return referenciaOrigen; }
    public void setReferenciaOrigen(String referenciaOrigen) { this.referenciaOrigen = referenciaOrigen; }
}
