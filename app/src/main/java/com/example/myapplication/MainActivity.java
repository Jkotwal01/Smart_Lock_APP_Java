package com.example.myapplication;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricPrompt;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String HARDCODED_PIN = "1234";
    private static final String SECURITY_TOKEN = "MyUniqueSecretKey_99"; // Secret key for authentication
    // Standard SerialPortService ID for Bluetooth Classic (SPP)
    private static final UUID MY_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String ESP32_DEVICE_NAME = "ESP32_DoorLock"; // Change this to your ESP32 Bluetooth name

    private TextView tvStatus;
    private EditText etPin;
    private Button btnFingerprint, btnVerifyPin, btnOpen, btnClose, btnConnect;
    private ProgressBar progressBar;
    private android.widget.ImageView ivLockStatus;

    private Executor executor;
    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothSocket bluetoothSocket;
    private OutputStream outputStream;
    private boolean isConnected = false;
    private boolean isAuthenticated = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize UI
        tvStatus = findViewById(R.id.tvStatus);
        etPin = findViewById(R.id.etPin);
        btnFingerprint = findViewById(R.id.btnFingerprint);
        btnVerifyPin = findViewById(R.id.btnVerifyPin);
        btnOpen = findViewById(R.id.btnOpen);
        btnClose = findViewById(R.id.btnClose);
        btnConnect = findViewById(R.id.btnConnect);
        progressBar = findViewById(R.id.progressBar);
        ivLockStatus = findViewById(R.id.ivLockStatus);

        executor = ContextCompat.getMainExecutor(this);
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

        setupBiometric();

        btnConnect.setOnClickListener(v -> connectToBluetooth());

        btnFingerprint.setOnClickListener(v -> {
            if (checkBluetoothPermissions()) {
                biometricPrompt.authenticate(promptInfo);
            }
        });

        btnVerifyPin.setOnClickListener(v -> {
            String enteredPin = etPin.getText().toString();
            if (enteredPin.equals(HARDCODED_PIN)) {
                onAuthenticationSuccess();
            } else {
                Toast.makeText(MainActivity.this, "Wrong PIN", Toast.LENGTH_SHORT).show();
            }
        });

        btnOpen.setOnClickListener(v -> sendBluetoothCommand("OPEN", "Door Opened"));
        btnClose.setOnClickListener(v -> sendBluetoothCommand("CLOSE", "Door Closed"));
    }

    private void setupBiometric() {
        biometricPrompt = new BiometricPrompt(MainActivity.this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                Toast.makeText(getApplicationContext(), "Authentication error: " + errString, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                onAuthenticationSuccess();
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                Toast.makeText(getApplicationContext(), "Authentication failed", Toast.LENGTH_SHORT).show();
            }
        });

        promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Biometric Login")
                .setSubtitle("Log in using your biometric credential")
                .setNegativeButtonText("Use PIN")
                .build();
    }

    private void onAuthenticationSuccess() {
        isAuthenticated = true;
        Toast.makeText(this, "Authentication Successful", Toast.LENGTH_SHORT).show();
        updateButtonStates();
        
        // Update UI to show authenticated state
        tvStatus.setText(R.string.status_authenticated);
        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_authenticated));
    }

    private void connectToBluetooth() {
        if (!checkBluetoothPermissions()) {
            ActivityCompat.requestPermissions(this, getRequiredPermissions(), 1);
            return;
        }

        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, "Please enable Bluetooth", Toast.LENGTH_SHORT).show();
            return;
        }

        progressBar.setVisibility(View.VISIBLE);
        tvStatus.setText("Status: Connecting...");

        Executors.newSingleThreadExecutor().execute(() -> {
            boolean success = false;
            try {
                BluetoothDevice esp32Device = null;
                Set<BluetoothDevice> pairedDevices = bluetoothAdapter.getBondedDevices();

                for (BluetoothDevice device : pairedDevices) {
                    if (ESP32_DEVICE_NAME.equals(device.getName())) {
                        esp32Device = device;
                        break;
                    }
                }

                if (esp32Device != null) {
                    bluetoothSocket = esp32Device.createRfcommSocketToServiceRecord(MY_UUID);
                    bluetoothSocket.connect();
                    outputStream = bluetoothSocket.getOutputStream();
                    success = true;
                }
            } catch (IOException e) {
                e.printStackTrace();
                try {
                    if (bluetoothSocket != null) bluetoothSocket.close();
                } catch (IOException ignored) {}
            }

            final boolean finalSuccess = success;
            new Handler(Looper.getMainLooper()).post(() -> {
                progressBar.setVisibility(View.GONE);
                if (finalSuccess) {
                    isConnected = true;
                    tvStatus.setText(R.string.status_connected);
                    tvStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.status_authenticated));
                    ivLockStatus.setImageResource(android.R.drawable.ic_lock_idle_lock);
                    ivLockStatus.setColorFilter(ContextCompat.getColor(MainActivity.this, R.color.status_authenticated));
                    Toast.makeText(MainActivity.this, "Connected to ESP32", Toast.LENGTH_SHORT).show();
                    updateButtonStates();
                } else {
                    tvStatus.setText(R.string.status_disconnected);
                    tvStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.status_locked));
                    ivLockStatus.setImageResource(android.R.drawable.ic_lock_lock);
                    ivLockStatus.setColorFilter(ContextCompat.getColor(MainActivity.this, R.color.status_locked));
                    Toast.makeText(MainActivity.this, "Connection Failed. Make sure ESP32 is paired.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void sendBluetoothCommand(String command, String successMsg) {
        if (!isConnected || outputStream == null) {
            Toast.makeText(this, "Not connected to ESP32", Toast.LENGTH_SHORT).show();
            return;
        }

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String secureCommand = SECURITY_TOKEN + ":" + command;
                outputStream.write(secureCommand.getBytes());
                new Handler(Looper.getMainLooper()).post(() -> {
                    Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show();
                    if (command.equals("OPEN")) {
                        tvStatus.setText(R.string.status_unlocked);
                        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_unlocked));
                        ivLockStatus.setImageResource(android.R.drawable.ic_partial_secure);
                        ivLockStatus.setColorFilter(ContextCompat.getColor(this, R.color.status_unlocked));
                    } else {
                        tvStatus.setText(R.string.status_locked);
                        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_locked));
                        ivLockStatus.setImageResource(android.R.drawable.ic_lock_lock);
                        ivLockStatus.setColorFilter(ContextCompat.getColor(this, R.color.status_locked));
                    }
                });
            } catch (IOException e) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    Toast.makeText(this, "Send Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    isConnected = false;
                    updateButtonStates();
                });
            }
        });
    }

    private void updateButtonStates() {
        boolean canControl = isConnected && isAuthenticated;
        btnOpen.setEnabled(canControl);
        btnClose.setEnabled(canControl);
    }

    private boolean checkBluetoothPermissions() {
        for (String permission : getRequiredPermissions()) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private String[] getRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        } else {
            return new String[]{
                    Manifest.permission.BLUETOOTH,
                    Manifest.permission.BLUETOOTH_ADMIN,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (bluetoothSocket != null) bluetoothSocket.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
