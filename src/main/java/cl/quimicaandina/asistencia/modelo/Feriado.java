package cl.quimicaandina.asistencia.modelo;

import java.time.LocalDate;

/** Dia feriado del calendario laboral (tabla feriado). */
public class Feriado {

    private int id;
    private LocalDate fecha;
    private String descripcion;

    public Feriado() {
    }

    public Feriado(int id, LocalDate fecha, String descripcion) {
        this.id = id;
        this.fecha = fecha;
        this.descripcion = descripcion;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }

    @Override
    public String toString() {
        return fecha + " (" + descripcion + ")";
    }
}
