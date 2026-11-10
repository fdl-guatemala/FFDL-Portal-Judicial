package com.ffdl.webjudicial.juzgados.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "juzgados")
public class Juzgado {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 150)
    private String nombre;

    protected Juzgado() {}

    public Juzgado(String nombre) { this.nombre = nombre; }
    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
