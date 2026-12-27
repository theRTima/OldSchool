package com.oldschool.player;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

public class ServerFormActivity extends Activity {
    private final Handler handler = new Handler();
    private EditText name;
    private EditText url;
    private EditText user;
    private EditText password;
    private Button testSave;
    private TextView status;
    private boolean busy;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_server_form);
        name = (EditText) findViewById(R.id.server_name);
        url = (EditText) findViewById(R.id.server_url);
        user = (EditText) findViewById(R.id.server_user);
        password = (EditText) findViewById(R.id.server_password);
        testSave = (Button) findViewById(R.id.test_save);
        status = (TextView) findViewById(R.id.status);
        testSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                testAndSave();
            }
        });
        findViewById(R.id.cancel).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void testAndSave() {
        if (busy) return;
        String rawUrl = url.getText().toString();
        String u = SubsonicClient.normalizeUrl(rawUrl);
        if (u.length() == 0) {
            status.setText(R.string.server_url_required);
            return;
        }
        String n = name.getText().toString().trim();
        final Server s = new Server(n.length() > 0 ? n : u, u, user.getText().toString().trim(),
                password.getText().toString());
        busy = true;
        testSave.setEnabled(false);
        status.setText(R.string.connecting);
        Bg.run(new Runnable() {
            public void run() {
                final String err = new SubsonicClient(s).pingError();
                handler.post(new Runnable() {
                    public void run() {
                        busy = false;
                        if (isFinishing()) return;
                        testSave.setEnabled(true);
                        if (err == null) {
                            Servers.add(ServerFormActivity.this, s);
                            finish();
                        } else {
                            status.setText(getString(R.string.server_failed, err));
                        }
                    }
                });
            }
        });
    }
}
