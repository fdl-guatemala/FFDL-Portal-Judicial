package com.ffdl.webjudicial.correlativos.entity;
import jakarta.persistence.*;
@Entity
@Table(name="correlativos_sucursal")
public class CorrelativoSucursal {
    @Id @Column(name="sucursal_id") private Integer sucursalId;
    @Column(nullable=false) private Long siguiente;
    protected CorrelativoSucursal() {}
    public Long getSiguiente() { return siguiente; }
    public void setSiguiente(Long siguiente) { this.siguiente=siguiente; }
}
