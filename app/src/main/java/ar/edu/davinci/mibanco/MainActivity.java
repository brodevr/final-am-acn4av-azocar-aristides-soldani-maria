package ar.edu.davinci.mibanco;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private BancoRepositorio repo;
    private final List<Movimiento> movimientos = new ArrayList<>();
    private MovimientoAdapter adapter;

    private RecyclerView rvMovimientos;
    private TextView tvSaldo;
    private TextView tvSinMovimientos;

    private String nombre;
    private String email;

    private double saldo;
    private boolean saldoCargado = false;
    private boolean saldoVisible = true;
    private boolean inicializando = false;
    private boolean asignandoDatos = false;

    // Listeners de Firestore: se conectan en onStart y se cortan en onStop
    private ListenerRegistration listenerSaldo;
    private ListenerRegistration listenerMovimientos;

    private TextView tvSaludo;
    private TextView tvAvatar;

    // Cotizaciones del dólar
    private static final String[] CASAS = {"oficial", "blue", "bolsa"};
    private static final int[] NOMBRES_CASAS = {
            R.string.cotizacion_oficial, R.string.cotizacion_blue, R.string.cotizacion_mep};

    private LinearLayout llCotizaciones;
    private ProgressBar progressCotizaciones;
    private TextView tvErrorCotizaciones;
    private TextView tvCotizacionesActualizado;
    private Call<List<Cotizacion>> llamadaCotizaciones;

    // Recibe el resultado de TransferirActivity
    private final ActivityResultLauncher<Intent> transferirLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    resultado -> {
                        if (resultado.getResultCode() != RESULT_OK || resultado.getData() == null) {
                            return;
                        }
                        String destino = resultado.getData()
                                .getStringExtra(TransferirActivity.EXTRA_DESTINO);
                        double monto = resultado.getData()
                                .getDoubleExtra(TransferirActivity.EXTRA_MONTO, 0);
                        transferir(destino, monto);
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);

        FirebaseUser usuario = FirebaseAuth.getInstance().getCurrentUser();
        if (usuario == null) {
            irALogin();
            return;
        }

        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        repo = new BancoRepositorio(usuario.getUid());
        email = usuario.getEmail();
        nombre = usuario.getDisplayName();
        if (nombre == null || nombre.isEmpty()) {
            nombre = getString(R.string.saludo_generico);
        }

        rvMovimientos = findViewById(R.id.rvMovimientos);
        tvSaldo = findViewById(R.id.tvSaldo);
        tvSinMovimientos = findViewById(R.id.tvSinMovimientos);
        ImageView btnOjo = findViewById(R.id.btnOjo);
        Button btnTransferir = findViewById(R.id.btnTransferir);
        Button btnAlias = findViewById(R.id.btnAlias);
        TextView tvVerTodos = findViewById(R.id.tvVerTodos);
        tvSaludo = findViewById(R.id.tvSaludo);
        tvAvatar = findViewById(R.id.tvAvatar);
        ImageView btnLogout = findViewById(R.id.btnLogout);

        actualizarSaludo();
        tvAvatar.setOnClickListener(v ->
                startActivity(new Intent(this, PerfilActivity.class)));

        adapter = new MovimientoAdapter(movimientos,
                m -> DetalleMovimientoActivity.abrir(this, m));
        rvMovimientos.setLayoutManager(new LinearLayoutManager(this));
        rvMovimientos.setAdapter(adapter);

        actualizarSaldo();

        btnOjo.setOnClickListener(v -> {
            saldoVisible = !saldoVisible;
            actualizarSaldo();
        });

        btnTransferir.setOnClickListener(v -> {
            if (!saldoCargado) {
                return; // todavía no llegó el saldo de Firestore
            }
            Intent i = new Intent(this, TransferirActivity.class);
            i.putExtra(TransferirActivity.EXTRA_SALDO, saldo);
            transferirLauncher.launch(i);
        });

        btnAlias.setOnClickListener(v ->
                startActivity(new Intent(this, AliasActivity.class)));

        tvVerTodos.setOnClickListener(v ->
                startActivity(new Intent(this, MovimientosActivity.class)));

        btnLogout.setOnClickListener(v -> confirmarLogout());

        llCotizaciones = findViewById(R.id.llCotizaciones);
        progressCotizaciones = findViewById(R.id.progressCotizaciones);
        tvErrorCotizaciones = findViewById(R.id.tvErrorCotizaciones);
        tvCotizacionesActualizado = findViewById(R.id.tvCotizacionesActualizado);
        tvErrorCotizaciones.setOnClickListener(v -> cargarCotizaciones());
        cargarCotizaciones();
    }

    /**
     * Cada vez que la Home vuelve a verse (por ejemplo al volver de Perfil o Transferir)
     * se reconectan los listeners, así muestra el nombre, el saldo y los movimientos al día.
     */
    @Override
    protected void onStart() {
        super.onStart();
        if (repo == null) {
            return; // no hay sesión: onCreate ya mandó al Login
        }
        escucharSaldo();
        escucharMovimientos();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (listenerSaldo != null) {
            listenerSaldo.remove();
            listenerSaldo = null;
        }
        if (listenerMovimientos != null) {
            listenerMovimientos.remove();
            listenerMovimientos = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Si la Activity se cierra antes de que llegue la respuesta, cancelamos la llamada
        if (llamadaCotizaciones != null) {
            llamadaCotizaciones.cancel();
        }
    }

    /**
     * Pide las cotizaciones a DolarApi con Retrofit.
     * enqueue() hace la llamada en un hilo de fondo y ejecuta el callback en el hilo principal,
     * así que desde onResponse se puede tocar la UI directamente.
     */
    private void cargarCotizaciones() {
        progressCotizaciones.setVisibility(View.VISIBLE);
        tvErrorCotizaciones.setVisibility(View.GONE);
        llCotizaciones.removeAllViews();

        llamadaCotizaciones = DolarApiCliente.get().getDolares();
        llamadaCotizaciones.enqueue(new Callback<List<Cotizacion>>() {
            @Override
            public void onResponse(@NonNull Call<List<Cotizacion>> call,
                                   @NonNull Response<List<Cotizacion>> response) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progressCotizaciones.setVisibility(View.GONE);
                if (response.isSuccessful() && response.body() != null) {
                    mostrarCotizaciones(response.body());
                } else {
                    tvErrorCotizaciones.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Cotizacion>> call, @NonNull Throwable t) {
                if (call.isCanceled() || isFinishing() || isDestroyed()) {
                    return;
                }
                progressCotizaciones.setVisibility(View.GONE);
                tvErrorCotizaciones.setVisibility(View.VISIBLE);
            }
        });
    }

    /** Infla una tarjeta por cada tipo de dólar que mostramos, en el orden de CASAS. */
    private void mostrarCotizaciones(List<Cotizacion> cotizaciones) {
        LayoutInflater inflater = LayoutInflater.from(this);
        Date masReciente = null;

        for (int i = 0; i < CASAS.length; i++) {
            Cotizacion c = buscar(cotizaciones, CASAS[i]);
            if (c == null || c.getVenta() == null) {
                continue;
            }
            View item = inflater.inflate(R.layout.item_cotizacion, llCotizaciones, false);
            ((TextView) item.findViewById(R.id.tvCasa)).setText(NOMBRES_CASAS[i]);
            ((TextView) item.findViewById(R.id.tvVenta)).setText(formatearDolar(c.getVenta()));
            ((TextView) item.findViewById(R.id.tvCompra)).setText(getString(
                    R.string.cotizacion_compra,
                    c.getCompra() != null ? formatearDolar(c.getCompra()) : "—"));
            llCotizaciones.addView(item);

            Date fecha = parsearFecha(c.getFechaActualizacion());
            if (fecha != null && (masReciente == null || fecha.after(masReciente))) {
                masReciente = fecha;
            }
        }

        if (llCotizaciones.getChildCount() == 0) {
            tvErrorCotizaciones.setVisibility(View.VISIBLE);
        }
        tvCotizacionesActualizado.setText(masReciente == null ? "" : getString(
                R.string.cotizacion_actualizado,
                MovimientoAdapter.formatearFecha(this, masReciente)));
    }

    private static Cotizacion buscar(List<Cotizacion> lista, String casa) {
        for (Cotizacion c : lista) {
            if (casa.equals(c.getCasa())) {
                return c;
            }
        }
        return null;
    }

    private static String formatearDolar(double valor) {
        NumberFormat formato = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-AR"));
        formato.setMaximumFractionDigits(0);
        return "$" + formato.format(valor);
    }

    /** DolarApi devuelve fechas ISO 8601 en UTC, por ejemplo 2026-11-15T12:00:00.000Z. */
    private static Date parsearFecha(String iso) {
        if (iso == null) {
            return null;
        }
        try {
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.US).parse(iso);
        } catch (ParseException e) {
            return null;
        }
    }

    /** Escucha en tiempo real el documento del usuario (nombre, saldo, alias y CBU). */
    private void escucharSaldo() {
        listenerSaldo = repo.usuario().addSnapshotListener((doc, error) -> {
            if (error != null) {
                Toast.makeText(this, R.string.msg_error_carga, Toast.LENGTH_SHORT).show();
                return;
            }
            if (doc == null) {
                return;
            }
            inicializarSiHaceFalta(doc);
            asignarDatosSiHaceFalta(doc);

            // El nombre puede cambiar desde el Perfil: lo tomamos siempre de Firestore
            String nombreGuardado = doc.getString(BancoRepositorio.CAMPO_NOMBRE);
            if (nombreGuardado != null && !nombreGuardado.isEmpty()
                    && !nombreGuardado.equals(nombre)) {
                nombre = nombreGuardado;
                actualizarSaludo();
            }

            Double valor = doc.getDouble(BancoRepositorio.CAMPO_SALDO);
            if (valor != null) {
                saldo = valor;
                saldoCargado = true;
                actualizarSaldo();
            }
        });
    }

    /** Primera entrada del usuario: crea los movimientos de demostración. */
    private void inicializarSiHaceFalta(DocumentSnapshot doc) {
        boolean listo = doc.exists() && Boolean.TRUE.equals(doc.getBoolean(BancoRepositorio.CAMPO_DEMO));
        // Un "no existe" leído del caché local puede ser falso: esperamos al servidor
        boolean dudoso = !doc.exists() && doc.getMetadata().isFromCache();
        if (listo || dudoso || inicializando) {
            return;
        }
        inicializando = true;
        repo.inicializarCuenta(this, doc.exists(), nombre, email)
                .addOnCompleteListener(this, t -> inicializando = false);
    }

    /**
     * Escucha los últimos movimientos. En lugar de recargar toda la lista,
     * aplica solo los cambios que informa Firestore, con su animación.
     */
    private void escucharMovimientos() {
        // Al reconectar, Firestore vuelve a mandar todos los movimientos como "nuevos":
        // vaciamos la lista para no duplicarlos
        int anteriores = movimientos.size();
        movimientos.clear();
        adapter.notifyItemRangeRemoved(0, anteriores);

        listenerMovimientos = repo.ultimosMovimientos().addSnapshotListener((snap, error) -> {
            if (error != null || snap == null) {
                return;
            }
            aplicarCambios(snap);
            tvSinMovimientos.setVisibility(movimientos.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private void aplicarCambios(QuerySnapshot snap) {
        for (DocumentChange cambio : snap.getDocumentChanges()) {
            Movimiento m = Movimiento.desdeDocumento(cambio.getDocument());
            int anterior = cambio.getOldIndex();
            int nuevo = cambio.getNewIndex();

            switch (cambio.getType()) {
                case ADDED:
                    movimientos.add(nuevo, m);
                    adapter.notifyItemInserted(nuevo);
                    break;
                case MODIFIED:
                    // Pasa, por ejemplo, cuando el servidor confirma la fecha real
                    movimientos.remove(anterior);
                    movimientos.add(nuevo, m);
                    if (anterior != nuevo) {
                        adapter.notifyItemMoved(anterior, nuevo);
                    }
                    adapter.notifyItemChanged(nuevo);
                    break;
                case REMOVED:
                    // El 6.º movimiento sale del límite de 5 cuando entra uno nuevo
                    movimientos.remove(anterior);
                    adapter.notifyItemRemoved(anterior);
                    break;
            }
        }
    }

    private void transferir(String destino, double monto) {
        String titulo = getString(R.string.mov_transferencia_a, destino);
        // La UI se actualiza sola por los listeners; acá solo informamos el resultado
        repo.transferir(titulo, destino, monto)
                .addOnSuccessListener(this, v -> {
                    rvMovimientos.smoothScrollToPosition(0);
                    Toast.makeText(this, R.string.msg_transferencia_ok, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(this, e ->
                        Toast.makeText(this, R.string.msg_transferencia_error, Toast.LENGTH_LONG).show());
    }

    private void actualizarSaldo() {
        if (!saldoCargado) {
            tvSaldo.setText(R.string.saldo_cargando);
        } else if (saldoVisible) {
            tvSaldo.setText(formatearPesos(saldo));
        } else {
            tvSaldo.setText(R.string.saldo_oculto);
        }
    }

    static String formatearPesos(double monto) {
        NumberFormat formato = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-AR"));
        formato.setMinimumFractionDigits(2);
        formato.setMaximumFractionDigits(2);
        return "$ " + formato.format(monto);
    }

    private void confirmarLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_logout_titulo)
                .setMessage(R.string.dialog_logout_mensaje)
                .setNegativeButton(R.string.dialog_cancelar, null)
                .setPositiveButton(R.string.btn_cerrar_sesion, (dialog, which) -> {
                    FirebaseAuth.getInstance().signOut();
                    Toast.makeText(this, R.string.msg_sesion_cerrada, Toast.LENGTH_SHORT).show();
                    irALogin();
                })
                .show();
    }

    private void irALogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void actualizarSaludo() {
        tvSaludo.setText(getString(R.string.saludo_nombre, primerNombre(nombre)));
        tvAvatar.setText(iniciales(nombre));
    }

    /** Si a la cuenta le falta el CBU o el alias, se generan una sola vez. */
    private void asignarDatosSiHaceFalta(DocumentSnapshot doc) {
        boolean completo = doc.getString(BancoRepositorio.CAMPO_ALIAS) != null
                && doc.getString(BancoRepositorio.CAMPO_CBU) != null;
        if (!doc.exists() || completo || asignandoDatos) {
            return;
        }
        asignandoDatos = true;
        repo.asegurarDatosCuenta(nombre)
                .addOnCompleteListener(this, t -> asignandoDatos = false);
    }

    static String primerNombre(String nombre) {
        return nombre.trim().split("\\s+")[0];
    }

    static String iniciales(String nombre) {
        String[] partes = nombre.trim().split("\\s+");
        StringBuilder resultado = new StringBuilder();
        for (int i = 0; i < Math.min(2, partes.length); i++) {
            if (!partes[i].isEmpty()) {
                resultado.append(Character.toUpperCase(partes[i].charAt(0)));
            }
        }
        return resultado.toString();
    }
}