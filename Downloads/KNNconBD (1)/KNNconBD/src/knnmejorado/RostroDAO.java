package knnmejorado;

import java.sql.*;
import java.util.List;

public class RostroDAO {

    // ── Configuración de conexión
    private static final String HOST     = "127.0.0.1";
    private static final String USUARIO  = "root";
    private static final String PASSWORD = "Ronaldo349810";
    private static final String BASE     = "knn_facial";
    private static final int    PUERTO   = 3306;
    // ──────────────────────────────────────────────────────────────────────

    private static Connection conectar() throws SQLException {
        String url = String.format(
                "jdbc:mysql://%s:%d/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
                HOST, PUERTO, BASE
        );
        return DriverManager.getConnection(url, USUARIO, PASSWORD);
    }

    public static boolean verificarConexion() {
        try (Connection c = conectar()) {
            return c != null && !c.isClosed();
        } catch (Exception e) {
            System.err.println("MySQL no disponible: " + e.getMessage());
            return false;
        }
    }

    public static void cargarTodos(List<String> nombres, List<double[]> descriptores) {
        String sql = "SELECT nombre, desc0, desc1, desc2, desc3, desc4 FROM rostros ORDER BY id";
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                nombres.add(rs.getString("nombre"));
                descriptores.add(new double[]{
                        rs.getDouble("desc0"), rs.getDouble("desc1"),
                        rs.getDouble("desc2"), rs.getDouble("desc3"),
                        rs.getDouble("desc4")
                });
            }
            System.out.println("📦 BD cargada: " + nombres.size() + " muestra(s)");

        } catch (SQLException e) {
            System.err.println("Error al cargar rostros: " + e.getMessage());
        }
    }

    public static boolean guardarRostro(String nombre, double[] desc) {
        String sql = "INSERT INTO rostros (nombre, desc0, desc1, desc2, desc3, desc4) VALUES (?,?,?,?,?,?)";
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, nombre);
            for (int i = 0; i < 5; i++)
                ps.setDouble(i + 2, (desc != null && i < desc.length) ? desc[i] : 0.0);
            ps.executeUpdate();
            return true;

        } catch (SQLException e) {
            System.err.println("Error al guardar rostro: " + e.getMessage());
            return false;
        }
    }

    public static int eliminarPorNombre(String nombre) {
        String sql = "DELETE FROM rostros WHERE nombre = ?";
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, nombre);
            int filas = ps.executeUpdate();
            System.out.println("🗑 Eliminadas " + filas + " fila(s) de '" + nombre + "'");
            return filas;

        } catch (SQLException e) {
            System.err.println("Error al eliminar rostro: " + e.getMessage());
            return -1;
        }
    }

    public static int contarMuestras() {
        try (Connection c = conectar();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM rostros")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            return -1;
        }
    }
}