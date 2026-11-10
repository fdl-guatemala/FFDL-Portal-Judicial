package com.ffdl.webjudicial.categoriasdocumentos.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "categorias_documento")
public class CategoriaDocumento {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 100)
    private String nombre;

    protected CategoriaDocumento() {}

    public CategoriaDocumento(String nombre) { this.nombre = nombre; }
    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
