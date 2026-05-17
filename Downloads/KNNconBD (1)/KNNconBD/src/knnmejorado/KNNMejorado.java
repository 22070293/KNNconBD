package knnmejorado;

import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.CascadeClassifier;
import org.opencv.videoio.VideoCapture;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.*;
import java.util.List;

public class KNNMejorado {

    // ─── UI ────────────────────────────────────────────────────────────────────
    static JFrame       frame;
    static JLabel       videoLabel;
    static JLabel       statusLabel;
    static JLabel       dbStatusLabel;
    static JTextArea    logArea;
    static JList<String> listaRegistrados;
    static DefaultListModel<String> listModel = new DefaultListModel<>();
    static boolean running = true;

    // ─── Cascades ──────────────────────────────────────────────────────────────
    static CascadeClassifier faceCascade;
    static CascadeClassifier eyeCascade;
    static CascadeClassifier smileCascade;

    // base de datos de rostros
    static List<String>   nombresDB      = new ArrayList<>();
    static List<double[]> descriptoresDB = new ArrayList<>();

    // configuracion
    static final int    K                  = 3;
    static final double UMBRAL_DESCONOCIDO = 0.15;

    // capturas
    static List<Rect>     ultimosRostros = new ArrayList<>();
    static List<String>   ultimosNombres = new ArrayList<>();
    static List<double[]> ultimosDescs   = new ArrayList<>();

    // registros
    static volatile boolean modoRegistro    = false;
    static volatile String  nombrePendiente = "";


    public static void main(String[] args) {

        //OpenCV
        try {
            System.load("/Users/chrisdavila/opencv-install/share/java/opencv4/libopencv_java4140.dylib");
            System.loadLibrary(Core.NATIVE_LIBRARY_NAME);
            System.out.println("✅ OpenCV " + Core.VERSION);
        } catch (Exception | UnsatisfiedLinkError e) {
            JOptionPane.showMessageDialog(null,
                    "Error al cargar OpenCV:\n" + e.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        //Cascades
        faceCascade  = new CascadeClassifier();
        eyeCascade   = new CascadeClassifier();
        smileCascade = new CascadeClassifier();
        String base = System.getProperty("user.dir");
        String[] facePaths  = { "haarcascade_frontalface_alt.xml",
                base + "/src/knnmejorado/haarcascade_frontalface_alt.xml",
                base + "/haarcascade_frontalface_alt.xml" };
        String[] eyePaths   = { "haarcascade_eye.xml",
                base + "/src/knnmejorado/haarcascade_eye.xml",
                base + "/haarcascade_eye.xml" };
        String[] smilePaths = { "haarcascade_smile.xml",
                base + "/src/knnmejorado/haarcascade_smile.xml",
                base + "/haarcascade_smile.xml" };

        if (!cargarCascade(faceCascade, facePaths) || !cargarCascade(eyeCascade, eyePaths)) {
            JOptionPane.showMessageDialog(null,
                    "No se encontraron los XML de rostro/ojos.\nCópialos a: " + base,
                    "Error XML", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (!cargarCascade(smileCascade, smilePaths))
            System.out.println("⚠️ smile.xml no encontrado");

        // UI
        construirUI();

        // Conexión MySQL y carga inicial
        inicializarBaseDeDatos();

        // Loop de cámara
        new Thread(KNNMejorado::loopCaptura).start();
    }

    //  INICIALIZACIÓN DE LA BASE DE DATOS
    static void inicializarBaseDeDatos() {
        boolean conectado = RostroDAO.verificarConexion();

        SwingUtilities.invokeLater(() -> {
            if (conectado) {
                dbStatusLabel.setText("🟢 MySQL conectado");
                dbStatusLabel.setForeground(new Color(0, 150, 0));
            } else {
                dbStatusLabel.setText("🔴 MySQL sin conexión");
                dbStatusLabel.setForeground(Color.RED);
            }
        });

        if (!conectado) {
            log("⚠️ Sin conexión MySQL – trabajando solo en memoria");
            return;
        }

        // Cargar rostros guardados en la BD
        RostroDAO.cargarTodos(nombresDB, descriptoresDB);

        // Actualizar la lista visual con nombres únicos
        Set<String> unicos = new LinkedHashSet<>(nombresDB);
        SwingUtilities.invokeLater(() -> {
            listModel.clear();
            for (String n : unicos) listModel.addElement(n);
        });

        log("📦 BD cargada: " + nombresDB.size() + " muestra(s), "
                + unicos.size() + " persona(s)");
    }

    //  CONSTRUCCIÓN DE LA INTERFAZ
    static void construirUI() {
        frame = new JFrame("KNN – Reconocimiento Facial  |  MySQL");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setLayout(new BorderLayout(6, 6));

        // Video
        videoLabel = new JLabel();
        videoLabel.setHorizontalAlignment(SwingConstants.CENTER);
        videoLabel.setBackground(Color.BLACK);
        videoLabel.setOpaque(true);
        videoLabel.setPreferredSize(new Dimension(700, 530));

        JPanel panelNorte = new JPanel(new BorderLayout());

        statusLabel = new JLabel("Iniciando...", SwingConstants.CENTER);
        statusLabel.setFont(new Font("Arial", Font.BOLD, 13));
        statusLabel.setForeground(new Color(30, 120, 30));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));

        dbStatusLabel = new JLabel("⏳ Conectando a MySQL...", SwingConstants.CENTER);
        dbStatusLabel.setFont(new Font("Arial", Font.PLAIN, 11));
        dbStatusLabel.setForeground(Color.GRAY);
        dbStatusLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));

        panelNorte.add(statusLabel,   BorderLayout.NORTH);
        panelNorte.add(dbStatusLabel, BorderLayout.SOUTH);

        //Panel derecho
        JPanel panelDerecho = new JPanel(new BorderLayout(4, 8));
        panelDerecho.setPreferredSize(new Dimension(220, 0));
        panelDerecho.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 8));

        listaRegistrados = new JList<>(listModel);
        listaRegistrados.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane scrollLista = new JScrollPane(listaRegistrados);
        scrollLista.setBorder(new TitledBorder("👥 Rostros registrados"));
        scrollLista.setPreferredSize(new Dimension(210, 200));

        logArea = new JTextArea(8, 20);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logArea.setEditable(false);
        logArea.setBackground(new Color(20, 20, 20));
        logArea.setForeground(new Color(80, 230, 80));
        JScrollPane scrollLog = new JScrollPane(logArea);
        scrollLog.setBorder(new TitledBorder("📋 Log"));

        JButton btnRegistrar = new JButton("➕ Registrar rostro");
        btnRegistrar.setBackground(new Color(50, 140, 60));
        btnRegistrar.setForeground(Color.WHITE);
        btnRegistrar.setFont(new Font("Arial", Font.BOLD, 12));

        JButton btnEliminar = new JButton("🗑 Eliminar seleccionado");
        JButton btnDetener  = new JButton("⏹ Detener cámara");

        btnRegistrar.addActionListener(e -> iniciarRegistro());
        btnEliminar .addActionListener(e -> eliminarSeleccionado());
        btnDetener  .addActionListener(e -> {
            running = false;
            btnDetener.setEnabled(false);
            statusLabel.setText("Cámara detenida.");
        });

        JPanel panelBotones = new JPanel(new GridLayout(3, 1, 4, 4));
        panelBotones.add(btnRegistrar);
        panelBotones.add(btnEliminar);
        panelBotones.add(btnDetener);

        panelDerecho.add(scrollLista,  BorderLayout.NORTH);
        panelDerecho.add(scrollLog,    BorderLayout.CENTER);
        panelDerecho.add(panelBotones, BorderLayout.SOUTH);

        frame.add(panelNorte,   BorderLayout.NORTH);
        frame.add(videoLabel,   BorderLayout.CENTER);
        frame.add(panelDerecho, BorderLayout.EAST);

        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    static void loopCaptura() {
        VideoCapture cam = new VideoCapture(0);
        if (!cam.isOpened()) {
            SwingUtilities.invokeLater(() ->
                    JOptionPane.showMessageDialog(frame,
                            "No se pudo abrir la cámara.\nVerifica permisos.",
                            "Error cámara", JOptionPane.ERROR_MESSAGE));
            return;
        }

        Mat frameMat = new Mat();
        Mat gris     = new Mat();

        while (running) {
            if (!cam.read(frameMat) || frameMat.empty()) continue;
            try { Thread.sleep(30); } catch (InterruptedException ignored) {}

            Imgproc.cvtColor(frameMat, gris, Imgproc.COLOR_BGR2GRAY);
            Imgproc.equalizeHist(gris, gris);

            MatOfRect matRostros = new MatOfRect();
            faceCascade.detectMultiScale(gris, matRostros,
                    1.1, 4, 0, new Size(80, 80), new Size());

            Rect[] nuevos = matRostros.toArray();
            if (nuevos.length > 0) {
                ultimosRostros.clear();
                ultimosNombres.clear();
                ultimosDescs.clear();
                Collections.addAll(ultimosRostros, nuevos);

                for (Rect r : ultimosRostros) {
                    double[] desc = calcularDescriptor(gris, frameMat, r);
                    ultimosDescs.add(desc);
                    ultimosNombres.add(clasificarKNN(desc));
                }
            }

            // Modo registro
            if (modoRegistro && !ultimosRostros.isEmpty() && !nombrePendiente.isEmpty()) {
                double[] desc = ultimosDescs.isEmpty()
                        ? calcularDescriptor(gris, frameMat, ultimosRostros.get(0))
                        : ultimosDescs.get(0);
                registrarRostro(nombrePendiente, desc);
                modoRegistro    = false;
                nombrePendiente = "";
            }

            dibujarResultados(frameMat, gris);

            BufferedImage img = matABufferedImage(frameMat);
            SwingUtilities.invokeLater(() -> {
                videoLabel.setIcon(new ImageIcon(img));
                frame.pack();
            });
        }

        cam.release();
        frameMat.release();
        gris.release();
    }

    //Descripcion KNN
    static double[] calcularDescriptor(Mat gris, Mat frameMat, Rect r) {
        double[] desc = new double[5];
        desc[4] = (double) r.width / frameMat.cols();
        desc[1] = (double) r.height / r.width;

        Rect zonaOjos = intersectar(
                new Rect(r.x, r.y, r.width, r.height / 2),
                new Rect(0, 0, gris.cols(), gris.rows()));
        if (zonaOjos.width <= 0 || zonaOjos.height <= 0) return desc;

        Mat roiOjos = gris.submat(zonaOjos);
        MatOfRect matOjos = new MatOfRect();
        eyeCascade.detectMultiScale(roiOjos, matOjos,
                1.1, 5, 0, new Size(20, 20), new Size());

        Rect[] ojos = matOjos.toArray();
        if (ojos.length >= 2) {
            Arrays.sort(ojos, Comparator.comparingInt(o -> o.x));
            Rect ojoIzq = ojos[0], ojoDer = ojos[1];

            double cxIzq = ojoIzq.x + ojoIzq.width  / 2.0;
            double cyIzq = ojoIzq.y + ojoIzq.height / 2.0;
            double cxDer = ojoDer.x + ojoDer.width   / 2.0;
            double cyDer = ojoDer.y + ojoDer.height  / 2.0;

            double dx = cxDer - cxIzq, dy = cyDer - cyIzq;
            desc[0] = Math.sqrt(dx * dx + dy * dy) / r.width;
            desc[2] = cyIzq / r.height;
            desc[3] = cyDer / r.height;

            Rect colorZona = intersectar(
                    new Rect(r.x, r.y, r.width, r.height / 2),
                    new Rect(0, 0, frameMat.cols(), frameMat.rows()));
            if (colorZona.width > 0 && colorZona.height > 0) {
                Mat roiColor = frameMat.submat(colorZona);
                for (Rect ojo : ojos) {
                    org.opencv.core.Point centro = new org.opencv.core.Point(
                            ojo.x + ojo.width / 2.0, ojo.y + ojo.height / 2.0);
                    Imgproc.circle(roiColor, centro,
                            (int) Math.round((ojo.width + ojo.height) / 4.0),
                            new Scalar(255, 80, 0), 2);
                }
                Imgproc.line(roiColor,
                        new org.opencv.core.Point(cxIzq, cyIzq),
                        new org.opencv.core.Point(cxDer, cyDer),
                        new Scalar(0, 255, 255), 1);
            }
        } else if (ojos.length == 1) {
            Rect ojo = ojos[0];
            desc[0] = (ojo.x + ojo.width  / 2.0) / r.width;
            desc[2] = (ojo.y + ojo.height / 2.0) / r.height;
            desc[3] = desc[2];
        }
        return desc;
    }

    //  KNN
    static String clasificarKNN(double[] desc) {
        if (descriptoresDB.isEmpty()) return "?";

        List<double[]> distNombre = new ArrayList<>();
        for (int i = 0; i < descriptoresDB.size(); i++)
            distNombre.add(new double[]{ distanciaEuclidiana(desc, descriptoresDB.get(i)), i });
        distNombre.sort(Comparator.comparingDouble(a -> a[0]));

        double distMinima = distNombre.get(0)[0];
        if (distMinima > UMBRAL_DESCONOCIDO) {
            log("⚠️  DESCONOCIDO detectado (dist=" + String.format("%.3f", distMinima) + ")");
            return "DESCONOCIDO";
        }

        Map<String, Integer> votos = new LinkedHashMap<>();
        int k = Math.min(K, distNombre.size());
        for (int i = 0; i < k; i++) {
            String nombre = nombresDB.get((int) distNombre.get(i)[1]);
            votos.merge(nombre, 1, Integer::sum);
        }
        return votos.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("?");
    }

    //  Resultados
    static void dibujarResultados(Mat frameMat, Mat gris) {
        int totalSonrisas = 0;
        boolean _hayDesconocido = false;

        for (int i = 0; i < ultimosRostros.size(); i++) {
            Rect r       = ultimosRostros.get(i);
            String nombre = (i < ultimosNombres.size()) ? ultimosNombres.get(i) : "?";
            double[] desc = (i < ultimosDescs.size())   ? ultimosDescs.get(i)   : new double[5];

            boolean desconocido = nombre.equals("DESCONOCIDO");
            if (desconocido) _hayDesconocido = true;

            Scalar colorRect = nombre.equals("?")   ? new Scalar(0, 230, 230)
                    : desconocido           ? new Scalar(0, 0, 220)
                      :                         new Scalar(0, 220, 0);

            Imgproc.rectangle(frameMat,
                    new org.opencv.core.Point(r.x, r.y),
                    new org.opencv.core.Point(r.x + r.width, r.y + r.height),
                    colorRect, 2);
            Imgproc.putText(frameMat,
                    desconocido ? "⚠ DESCONOCIDO" : nombre,
                    new org.opencv.core.Point(r.x, Math.max(r.y - 10, 15)),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 0.65, colorRect, 2);
            Imgproc.putText(frameMat,
                    String.format("Δojos: %.3f", desc[0]),
                    new org.opencv.core.Point(r.x, r.y + r.height + 18),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 0.50, new Scalar(200, 200, 200), 1);

            // Sonrisa
            if (!smileCascade.empty()) {
                Rect zonaBoca = intersectar(
                        new Rect(r.x, r.y + r.height / 2, r.width, r.height / 2),
                        new Rect(0, 0, gris.cols(), gris.rows()));
                if (zonaBoca.width > 0 && zonaBoca.height > 0) {
                    Mat roiBocaGris  = gris    .submat(zonaBoca);
                    Mat roiBocaColor = frameMat.submat(zonaBoca);
                    MatOfRect sonrisas = new MatOfRect();
                    smileCascade.detectMultiScale(roiBocaGris, sonrisas,
                            1.7, 20, 0, new Size(25, 15), new Size());
                    for (Rect s : sonrisas.toArray()) {
                        Imgproc.rectangle(roiBocaColor,
                                new org.opencv.core.Point(s.x, s.y),
                                new org.opencv.core.Point(s.x + s.width, s.y + s.height),
                                new Scalar(0, 0, 220), 2);
                        totalSonrisas++;
                    }
                }
            }
        }

        // Barra inferior
        Imgproc.rectangle(frameMat,
                new org.opencv.core.Point(0, frameMat.rows() - 32),
                new org.opencv.core.Point(frameMat.cols(), frameMat.rows()),
                new Scalar(0, 0, 0), -1);
        Imgproc.putText(frameMat,
                String.format("Rostros: %d  |  Sonrisas: %d  |  BD: %d  |  K=%d  |  Umbral=%.2f",
                        ultimosRostros.size(), totalSonrisas,
                        descriptoresDB.size(), K, UMBRAL_DESCONOCIDO),
                new org.opencv.core.Point(8, frameMat.rows() - 10),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.55, new Scalar(255, 255, 255), 1);

        if (modoRegistro)
            Imgproc.putText(frameMat, "📸 CAPTURANDO: " + nombrePendiente,
                    new org.opencv.core.Point(10, 40),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 0.80, new Scalar(0, 255, 255), 2);

        final boolean hayDesconocido = _hayDesconocido;
        final String estado = hayDesconocido            ? "⚠️ ROSTRO DESCONOCIDO DETECTADO"
                : !ultimosNombres.isEmpty() && !ultimosNombres.get(0).equals("?")
                  ? "✅ " + String.join(", ", ultimosNombres)
                  : !ultimosRostros.isEmpty()             ? "🔍 " + ultimosRostros.size() + " rostro(s) – sin entrenar"
                    :                                         "🔍 Buscando rostros...";

        SwingUtilities.invokeLater(() -> {
            statusLabel.setText(estado);
            statusLabel.setForeground(hayDesconocido ? Color.RED : new Color(30, 120, 30));
        });
    }

    //  REGISTRO DE ROSTROS  ← MODIFICADO: ahora persiste en MySQL
    static void iniciarRegistro() {
        if (ultimosRostros.isEmpty()) {
            JOptionPane.showMessageDialog(frame,
                    "No hay rostros en pantalla.\nPonte frente a la cámara primero.",
                    "Sin rostro", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String nombre = JOptionPane.showInputDialog(frame,
                "Nombre para este rostro:", "Registrar", JOptionPane.QUESTION_MESSAGE);
        if (nombre == null || nombre.trim().isEmpty()) return;
        nombrePendiente = nombre.trim();
        modoRegistro    = true;
        log("📸 Capturando: " + nombrePendiente);
    }

    static void registrarRostro(String nombre, double[] desc) {
        // 1. Guardar en memoria (KNN inmediato)
        nombresDB.add(nombre);
        descriptoresDB.add(desc);

        // 2. Persistir en MySQL
        boolean guardado = RostroDAO.guardarRostro(nombre, desc);

        log("✅ Registrado: " + nombre
                + String.format("  Δojos=%.3f", desc[0])
                + (guardado ? "  💾 MySQL OK" : "  ⚠️ solo en memoria"));

        SwingUtilities.invokeLater(() -> {
            if (!listModel.contains(nombre)) listModel.addElement(nombre);
            JOptionPane.showMessageDialog(frame,
                    "✅ \"" + nombre + "\" registrado correctamente.\n"
                            + "Dist. entre ojos: " + String.format("%.3f", desc[0]) + "\n"
                            + (guardado ? "💾 Guardado en MySQL" : "⚠️ Solo en memoria (sin conexión)"),
                    "Registro exitoso", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    //  ELIMINAR ROSTRO
    static void eliminarSeleccionado() {
        String sel = listaRegistrados.getSelectedValue();
        if (sel == null) { log("⚠ Nada seleccionado"); return; }

        int confirm = JOptionPane.showConfirmDialog(frame,
                "¿Eliminar todos los registros de \"" + sel + "\"?\n(También se borrará de MySQL)",
                "Confirmar", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        // Eliminar de memoria
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < nombresDB.size(); i++)
            if (nombresDB.get(i).equals(sel)) indices.add(i);
        for (int i = indices.size() - 1; i >= 0; i--) {
            nombresDB.remove((int) indices.get(i));
            descriptoresDB.remove((int) indices.get(i));
        }

        // Eliminar de MySQL
        int filas = RostroDAO.eliminarPorNombre(sel);

        listModel.removeElement(sel);
        log("🗑 Eliminado: " + sel + (filas >= 0 ? "  (" + filas + " filas en MySQL)" : "  (sin BD)"));
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UTILIDADES
    // ─────────────────────────────────────────────────────────────────────────
    static double distanciaEuclidiana(double[] a, double[] b) {
        double[] pesos = { 3.0, 1.0, 0.5, 0.5, 0.2 };
        double sum = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            double diff = (a[i] - b[i]) * pesos[i];
            sum += diff * diff;
        }
        return Math.sqrt(sum);
    }

    static boolean cargarCascade(CascadeClassifier cc, String[] rutas) {
        for (String r : rutas) if (cc.load(r)) return true;
        return false;
    }

    static Rect intersectar(Rect a, Rect b) {
        int x1 = Math.max(a.x, b.x), y1 = Math.max(a.y, b.y);
        int x2 = Math.min(a.x + a.width, b.x + b.width);
        int y2 = Math.min(a.y + a.height, b.y + b.height);
        return (x2 <= x1 || y2 <= y1) ? new Rect(0, 0, 0, 0) : new Rect(x1, y1, x2 - x1, y2 - y1);
    }

    static void log(String msg) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(msg + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
        System.out.println(msg);
    }

    static BufferedImage matABufferedImage(Mat mat) {
        int tipo = mat.channels() > 1 ? BufferedImage.TYPE_3BYTE_BGR : BufferedImage.TYPE_BYTE_GRAY;
        byte[] datos = new byte[(int)(mat.total() * mat.elemSize())];
        mat.get(0, 0, datos);
        BufferedImage img = new BufferedImage(mat.cols(), mat.rows(), tipo);
        System.arraycopy(datos, 0,
                ((DataBufferByte) img.getRaster().getDataBuffer()).getData(),
                0, datos.length);
        return img;
    }
}