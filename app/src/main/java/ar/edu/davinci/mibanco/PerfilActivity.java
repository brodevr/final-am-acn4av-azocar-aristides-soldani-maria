package ar.edu.davinci.mibanco;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Locale;

/**
 * Perfil del usuario: muestra sus datos de Firestore y permite editar nombre y alias.
 */
public class PerfilActivity extends AppCompatActivity {

    private BancoRepositorio repo;
    private FirebaseUser usuario;

    private TextInputLayout tilNombre;
    private TextInputLayout tilAlias;
    private TextInputEditText etNombre;
    private TextInputEditText etAlias;
    private TextView tvAvatar;
    private Button btnGuardar;
    private ProgressBar progress;

    // Valores guardados, para saber si el usuario cambió algo
    private String nombreActual = "";
    private String aliasActual = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_perfil);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainPerfil), (v, insets) -> {
            Insets barras = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(barras.left, barras.top, barras.right, barras.bottom);
            return insets;
        });

        usuario = FirebaseAuth.getInstance().getCurrentUser();
        if (usuario == null) {
            finish();
            return;
        }
        repo = new BancoRepositorio(usuario.getUid());

        tilNombre = findViewById(R.id.tilNombrePerfil);
        tilAlias = findViewById(R.id.tilAliasPerfil);
        etNombre = findViewById(R.id.etNombrePerfil);
        etAlias = findViewById(R.id.etAliasPerfil);
        tvAvatar = findViewById(R.id.tvAvatarPerfil);
        btnGuardar = findViewById(R.id.btnGuardarPerfil);
        progress = findViewById(R.id.progressPerfil);
        TextView tvEmail = findViewById(R.id.tvEmailPerfil);
        ImageView btnVolver = findViewById(R.id.btnVolverPerfil);

        tvEmail.setText(usuario.getEmail());
        btnVolver.setOnClickListener(v -> finish());
        btnGuardar.setOnClickListener(v -> guardar());

        cargarDatos();
    }

    /** Trae el documento del usuario desde Firestore y completa el formulario. */
    private void cargarDatos() {
        setCargando(true);
        repo.usuario().get()
                .addOnSuccessListener(this, this::mostrar)
                .addOnFailureListener(this, e -> {
                    setCargando(false);
                    Toast.makeText(this, R.string.msg_error_carga, Toast.LENGTH_SHORT).show();
                });
    }

    private void mostrar(DocumentSnapshot doc) {
        nombreActual = valor(doc.getString(BancoRepositorio.CAMPO_NOMBRE));
        aliasActual = valor(doc.getString(BancoRepositorio.CAMPO_ALIAS));
        String cbu = doc.getString(BancoRepositorio.CAMPO_CBU);

        etNombre.setText(nombreActual);
        etAlias.setText(aliasActual);
        tvAvatar.setText(MainActivity.iniciales(nombreActual.isEmpty() ? "?" : nombreActual));
        ((TextView) findViewById(R.id.tvCbuPerfil))
                .setText(cbu != null ? cbu : getString(R.string.dato_cargando));
        setCargando(false);
    }

    private void guardar() {
        tilNombre.setError(null);
        tilAlias.setError(null);

        String nombre = LoginActivity.texto(etNombre);
        String alias = LoginActivity.texto(etAlias).toLowerCase(Locale.ROOT);

        if (nombre.isEmpty()) {
            tilNombre.setError(getString(R.string.msg_nombre_vacio));
            return;
        }
        if (!alias.matches(BancoRepositorio.PATRON_ALIAS)) {
            tilAlias.setError(getString(R.string.msg_alias_invalido));
            return;
        }
        if (nombre.equals(nombreActual) && alias.equals(aliasActual)) {
            Toast.makeText(this, R.string.msg_sin_cambios, Toast.LENGTH_SHORT).show();
            return;
        }

        setCargando(true);
        repo.actualizarPerfil(nombre, alias)
                .addOnSuccessListener(this, v -> {
                    // También actualizamos el nombre en Firebase Auth, para que coincida
                    usuario.updateProfile(new UserProfileChangeRequest.Builder()
                            .setDisplayName(nombre)
                            .build());
                    Toast.makeText(this, R.string.msg_perfil_actualizado, Toast.LENGTH_SHORT).show();
                    finish(); // la Home ya escucha el documento y muestra el nombre nuevo
                })
                .addOnFailureListener(this, e -> {
                    setCargando(false);
                    Toast.makeText(this, R.string.msg_perfil_error, Toast.LENGTH_LONG).show();
                });
    }

    private void setCargando(boolean cargando) {
        progress.setVisibility(cargando ? View.VISIBLE : View.GONE);
        btnGuardar.setEnabled(!cargando);
    }

    private static String valor(String s) {
        return s == null ? "" : s;
    }
}