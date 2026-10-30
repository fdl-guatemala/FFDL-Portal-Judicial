package com.ffdl.webjudicial.oficiales.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "oficiales")
public class Oficial {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 100)
    private String nombre;

    protected Oficial() {}

    public Oficial(String nombre) { this.nombre = nombre; }
    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
