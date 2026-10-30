package com.ffdl.webjudicial.grupos.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "grupos")
public class Grupo {
    @Version
    @Column(nullable = false)
    private Long version;

    public Long getVersion() { return version; }
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 30)
    private String codigo;

    @Column(length = 150)
    private String nombre;

    protected Grupo() {}

    public Grupo(String codigo, String nombre) {
        this.codigo = codigo;
        this.nombre = nombre;
    }

    public Integer getId() { return id; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
