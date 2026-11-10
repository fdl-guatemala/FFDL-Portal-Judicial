package com.ffdl.webjudicial.documentos.entity;

import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.categoriasdocumentos.entity.CategoriaDocumento;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "documentos")
public class Documento {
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

    @Column(nullable = false, length = 255)
    private String nombre;

    @Column(nullable = false, length = 500)
    private String ruta;

    @Column(nullable = false, length = 100)
    private String tipo;

    @Column(name = "categoria_id", nullable = false)
    private Integer categoriaId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", insertable = false, updatable = false)
    private CategoriaDocumento categoria;

    @Column(name = "tamano_bytes", nullable = false)
    private Integer tamanoBytes;

    @Column(name = "subido_por", nullable = false)
    private Integer subidoPor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subido_por", insertable = false, updatable = false)
    private Usuario usuarioSubida;

    @CreationTimestamp
    @Column(name = "subido_en", nullable = false, updatable = false)
    private LocalDateTime subidoEn;

    protected Documento() {}

    public Documento(Integer casoId, Integer demandadoId, String nombre, String ruta, String tipo,
                     Integer tamanoBytes, Integer subidoPor) {
        this(casoId, demandadoId, nombre, ruta, tipo, 5, tamanoBytes, subidoPor);
    }

    public Documento(Integer casoId, Integer demandadoId, String nombre, String ruta, String tipo,
                     Integer categoriaId, Integer tamanoBytes, Integer subidoPor) {
        this.casoId = casoId;
        this.demandadoId = demandadoId;
        this.nombre = nombre;
        this.ruta = ruta;
        this.tipo = tipo;
        this.categoriaId = categoriaId;
        this.tamanoBytes = tamanoBytes;
        this.subidoPor = subidoPor;
    }

    public Integer getId() { return id; }
    public Integer getCasoId() { return casoId; }
    public void setCasoId(Integer casoId) { this.casoId = casoId; }
    public Caso getCaso() { return caso; }
    public Integer getDemandadoId() { return demandadoId; }
    public void setDemandadoId(Integer demandadoId) { this.demandadoId = demandadoId; }
    public Demandado getDemandado() { return demandado; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getRuta() { return ruta; }
    public void setRuta(String ruta) { this.ruta = ruta; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public Integer getCategoriaId() { return categoriaId; }
    public void setCategoriaId(Integer categoriaId) { this.categoriaId = categoriaId; }
    public CategoriaDocumento getCategoria() { return categoria; }
    public void setCategoria(CategoriaDocumento categoria) { this.categoria = categoria; }
    public Integer getTamanoBytes() { return tamanoBytes; }
    public void setTamanoBytes(Integer tamanoBytes) { this.tamanoBytes = tamanoBytes; }
    public Integer getSubidoPor() { return subidoPor; }
    public void setSubidoPor(Integer subidoPor) { this.subidoPor = subidoPor; }
    public Usuario getUsuarioSubida() { return usuarioSubida; }
    public LocalDateTime getSubidoEn() { return subidoEn; }
}
