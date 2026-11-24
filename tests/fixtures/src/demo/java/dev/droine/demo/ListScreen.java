package dev.droine.demo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public class ListScreen extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Pick one");
        List<String> l = new ArrayList<>();
        for (int i = 1; i <= getIntent().getIntExtra("n", 5); i++) l.add("Item " + i);
        ListView v = new ListView(this);
        v.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, l));
        v.setOnItemClickListener((p, x, i, id) -> { setResult(RESULT_OK, new Intent().putExtra("item", l.get(i))); finish(); });
        setContentView(v);
    }
}
