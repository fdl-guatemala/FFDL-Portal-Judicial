package com.ffdl.webjudicial.auditoria.entity;

import com.ffdl.webjudicial.usuarios.entity.Usuario;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "auditoria")
@Immutable
public class Auditoria {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 20)
    private String accion;

    @Column(nullable = false, length = 50)
    private String tabla;

    @Column(name = "registro_id", nullable = false)
    private Integer registroId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "valor_anterior", columnDefinition = "jsonb")
    private Map<String, Object> valorAnterior;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "valor_nuevo", columnDefinition = "jsonb")
    private Map<String, Object> valorNuevo;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime fecha;

    protected Auditoria() {}

    public Auditoria(Usuario usuario, String accion, String tabla, Integer registroId) {
        this.usuario = usuario;
        this.accion = accion;
        this.tabla = tabla;
        this.registroId = registroId;
    }

    public Long getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }
    public String getAccion() { return accion; }
    public void setAccion(String accion) { this.accion = accion; }
    public String getTabla() { return tabla; }
    public void setTabla(String tabla) { this.tabla = tabla; }
    public Integer getRegistroId() { return registroId; }
    public void setRegistroId(Integer registroId) { this.registroId = registroId; }
    public Map<String, Object> getValorAnterior() { return valorAnterior; }
    public void setValorAnterior(Map<String, Object> valorAnterior) { this.valorAnterior = valorAnterior; }
    public Map<String, Object> getValorNuevo() { return valorNuevo; }
    public void setValorNuevo(Map<String, Object> valorNuevo) { this.valorNuevo = valorNuevo; }
    public LocalDateTime getFecha() { return fecha; }
}
