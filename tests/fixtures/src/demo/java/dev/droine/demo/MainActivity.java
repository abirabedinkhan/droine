package dev.droine.demo;

import android.app.*;
import android.content.*;
import android.os.*;
import android.text.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.io.*;

public class MainActivity extends Activity {
    private int taps;
    private TextView status, info;
    private EditText name;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.main);
        status = findViewById(R.id.status);
        info = findViewById(R.id.info);
        name = findViewById(R.id.name);
        taps = getSharedPreferences("demo", MODE_PRIVATE).getInt("taps", 0);
        findViewById(R.id.list).setOnClickListener(v -> startActivityForResult(new Intent(this, ListScreen.class).putExtra("n", 30), 7));
        ((CheckBox) findViewById(R.id.check)).setOnCheckedChangeListener((x, c) -> info.setText("checked=" + c));
        ((SeekBar) findViewById(R.id.seek)).setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { info.setText("seek=" + p); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { Log.i("demo", "seek=" + s.getProgress()); }
        });
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { refresh(); }
        });
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("note.txt")))) {
            info.setText(r.readLine() + ", " + getResources().getQuantityString(R.plurals.items, 3, 3) + ", " + getResources().getStringArray(R.array.colors)[2] + ", app=" + DemoApp.created);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        Log.i("demo", "info=" + info.getText());
        new Thread(() -> runOnUiThread(() -> Log.i("demo", "background ok"))).start();
        refresh();
    }
    public void onTap(View v) {
        taps++;
        getSharedPreferences("demo", MODE_PRIVATE).edit().putInt("taps", taps).apply();
        refresh();
        if (taps == 3) new AlertDialog.Builder(this).setTitle("Three!").setMessage("You tapped three times.").setPositiveButton("OK", (d, w) -> Log.i("demo", "dialog ok")).setNegativeButton("Cancel", null).show();
    }
    @Override public boolean onCreateOptionsMenu(Menu m) { getMenuInflater().inflate(R.menu.main, m); return true; }
    @Override public boolean onOptionsItemSelected(MenuItem i) {
        Log.i("demo", "menu=" + i.getTitle());
        if (i.getItemId() != R.id.about) return super.onOptionsItemSelected(i);
        Toast.makeText(this, "About Droine", Toast.LENGTH_SHORT).show();
        return true;
    }
    private void refresh() {
        status.setText(getString(R.string.greeting, name.length() == 0 ? "world" : name.getText().toString(), taps));
        Log.i("demo", "status=" + status.getText());
    }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        info.setText(r == RESULT_OK ? "picked " + d.getStringExtra("item") : "cancelled");
        Log.i("demo", "result=" + info.getText());
    }
    @Override protected void onDestroy() { super.onDestroy(); Log.i("demo", "onDestroy main"); }
}
