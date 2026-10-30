package com.ffdl.webjudicial.estados.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "estados")
public class Estado {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 60)
    private String nombre;

    @Column(name = "es_final", nullable = false)
    private boolean esFinal;

    protected Estado() {}

    public Estado(String nombre, Boolean esFinal) {
        this.nombre = nombre;
        this.esFinal = esFinal;
    }

    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public boolean isEsFinal() { return esFinal; }
    public void setEsFinal(boolean esFinal) { this.esFinal = esFinal; }
}
