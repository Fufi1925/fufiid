package id.fuff.authenticator;

import android.app.Dialog;
import android.hardware.Camera;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.IOException;
import java.util.function.Consumer;

@SuppressWarnings("deprecation")
final class Scanner extends Dialog implements SurfaceHolder.Callback {
    private Camera camera;
    private final Consumer<String> result;
    private final Runnable unavailable;
    private final QRCodeReader reader = new QRCodeReader();

    Scanner(MainActivity activity, Consumer<String> result, Runnable unavailable) {
        super(activity);
        this.result = result;
        this.unavailable = unavailable;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        SurfaceView preview = new SurfaceView(activity);
        preview.setContentDescription("QR-Code vor die Kamera halten");
        preview.getHolder().addCallback(this);
        FrameLayout screen = new FrameLayout(activity);
        screen.setBackgroundColor(0xff09090b);
        screen.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        TextView instruction = new TextView(activity);
        instruction.setText("Einrichtungs-QR-Code scannen");
        instruction.setTextSize(18);
        instruction.setTextColor(0xfffafafa);
        instruction.setGravity(android.view.Gravity.CENTER);
        instruction.setBackgroundColor(0xde09090b);
        screen.addView(instruction, new FrameLayout.LayoutParams(-1, dp(64), android.view.Gravity.TOP));
        Button close = new Button(activity);
        close.setText("Abbrechen");
        close.setAllCaps(false);
        close.setOnClickListener(view -> dismiss());
        screen.addView(close, new FrameLayout.LayoutParams(-1, dp(56), android.view.Gravity.BOTTOM));
        setContentView(screen);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        try {
            camera = Camera.open();
            Camera.Parameters parameters = camera.getParameters();
            if (parameters.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(parameters);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(holder);
            Camera.Size size = parameters.getPreviewSize();
            camera.setPreviewCallback((data, source) -> {
                try {
                    PlanarYUVLuminanceSource image = new PlanarYUVLuminanceSource(
                            data, size.width, size.height, 0, 0, size.width, size.height, false);
                    String text = reader.decode(new BinaryBitmap(new HybridBinarizer(image))).getText();
                    dismiss();
                    result.accept(text);
                } catch (ReaderException ignored) {
                    reader.reset();
                }
            });
            camera.startPreview();
        } catch (IOException | RuntimeException error) {
            dismiss();
            unavailable.run();
        }
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
    @Override public void surfaceDestroyed(SurfaceHolder holder) { release(); }

    @Override public void dismiss() {
        release();
        super.dismiss();
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private void release() {
        if (camera == null) return;
        camera.setPreviewCallback(null);
        camera.release();
        camera = null;
    }
}
