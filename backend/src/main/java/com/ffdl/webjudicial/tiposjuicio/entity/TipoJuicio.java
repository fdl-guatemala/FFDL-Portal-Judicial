package com.ffdl.webjudicial.tiposjuicio.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "tipos_juicio")
public class TipoJuicio {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 80)
    private String nombre;

    protected TipoJuicio() {}

    public TipoJuicio(String nombre) { this.nombre = nombre; }
    public Integer getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
