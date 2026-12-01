package ar.edu.davinci.mibanco;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class AliasActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_alias);

        TextView tvAlias = findViewById(R.id.tvAlias);
        TextView tvCbu = findViewById(R.id.tvCbu);
        Button btnCopiarAlias = findViewById(R.id.btnCopiarAlias);
        Button btnCopiarCbu = findViewById(R.id.btnCopiarCbu);
        Button btnVolver = findViewById(R.id.btnVolverAlias);

        btnVolver.setOnClickListener(v -> finish());

        // Hasta que lleguen los datos no hay nada que copiar
        btnCopiarAlias.setEnabled(false);
        btnCopiarCbu.setEnabled(false);

        FirebaseUser usuario = FirebaseAuth.getInstance().getCurrentUser();
        if (usuario == null) {
            finish();
            return;
        }

        // Alias y CBU propios del usuario. Se escucha el documento en tiempo real:
        // si la Home todavía los está generando, aparecen apenas se guardan.
        new BancoRepositorio(usuario.getUid()).usuario().addSnapshotListener(this, (doc, error) -> {
            if (error != null) {
                Toast.makeText(this, R.string.msg_error_carga, Toast.LENGTH_SHORT).show();
                return;
            }
            if (doc == null) {
                return;
            }
            String alias = doc.getString(BancoRepositorio.CAMPO_ALIAS);
            String cbu = doc.getString(BancoRepositorio.CAMPO_CBU);
            if (alias != null) {
                tvAlias.setText(alias);
                btnCopiarAlias.setEnabled(true);
            }
            if (cbu != null) {
                tvCbu.setText(cbu);
                btnCopiarCbu.setEnabled(true);
            }
        });

        btnCopiarAlias.setOnClickListener(v ->
                copiar("alias", tvAlias.getText().toString(), R.string.msg_alias_copiado));

        btnCopiarCbu.setOnClickListener(v ->
                copiar("cbu", tvCbu.getText().toString(), R.string.msg_cbu_copiado));
    }

    private void copiar(String etiqueta, String valor, int mensaje) {
        ClipboardManager portapapeles =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        portapapeles.setPrimaryClip(ClipData.newPlainText(etiqueta, valor));
        Toast.makeText(this, mensaje, Toast.LENGTH_SHORT).show();
    }
}