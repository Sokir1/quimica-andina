package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Empleado;
import java.util.List;

/** Acceso a datos de empleados. */
public interface EmpleadoDao {

    /** Busca por correo; devuelve null si no existe. */
    Empleado buscarPorCorreo(String correo);

    boolean existeCorreo(String correo, int idExcluir);

    boolean existeRun(String run, int idExcluir);

    void crear(Empleado empleado);

    void modificar(Empleado empleado);

    /**
     * Guarda el hash PBKDF2 (o el SHA-256 heredado, solo durante la migración)
     * que ya calculó el servicio. La comparación de claves no vive en el DAO.
     */
    void actualizarClave(int idEmpleado, String claveHash);

    /** Borrado logico GU-03: cambia la marca activo sin eliminar filas. */
    void cambiarActivo(int idEmpleado, boolean activo);

    List<Empleado> listarTodos();
}
