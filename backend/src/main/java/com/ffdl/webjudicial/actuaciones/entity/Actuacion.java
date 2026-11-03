package com.ffdl.webjudicial.actuaciones.entity;

import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "actuaciones")
public class Actuacion {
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

    @Column(name = "demandado_id")
    private Integer demandadoId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demandado_id", insertable = false, updatable = false)
    private Demandado demandado;

    @Column(nullable = false)
    private LocalDate fecha;

    @Column(nullable = false, columnDefinition = "text")
    private String descripcion;

    @Column(name = "usuario_id", nullable = false)
    private Integer usuarioId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", insertable = false, updatable = false)
    private Usuario usuario;

    protected Actuacion() {}

    public Actuacion(Integer casoId, Integer demandadoId, LocalDate fecha, String descripcion, Integer usuarioId) {
        this.casoId = casoId;
        this.demandadoId = demandadoId;
        this.fecha = fecha;
        this.descripcion = descripcion;
        this.usuarioId = usuarioId;
    }

    public Integer getId() { return id; }
    public Integer getCasoId() { return casoId; }
    public void setCasoId(Integer casoId) { this.casoId = casoId; }
    public Caso getCaso() { return caso; }
    public Integer getDemandadoId() { return demandadoId; }
    public void setDemandadoId(Integer demandadoId) { this.demandadoId = demandadoId; }
    public Demandado getDemandado() { return demandado; }
    public LocalDate getFecha() { return fecha; }
    public void setFecha(LocalDate fecha) { this.fecha = fecha; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public Integer getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }
    public Usuario getUsuario() { return usuario; }
}
