package com.ffdl.webjudicial.tiposgarantia.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "tipos_garantia")
public class TipoGarantia {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 80)
    private String nombre;

    protected TipoGarantia() {}

    public TipoGarantia(String nombre) { this.nombre = nombre; }
    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
