package com.docuvault;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.docuvault.storage.DocumentStorage;
import java.io.File;

/** Shows a private document directly inside DocuVault without handing it to another app. */
public class DocumentPreviewActivity extends Activity {
    private ImageView imageView;
    private TextView pageLabel;
    private ParcelFileDescriptor descriptor;
    private PdfRenderer renderer;
    private int pageIndex;

    @Override protected void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(245,247,248));getWindow().setNavigationBarColor(Color.rgb(245,247,248));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.rgb(245,247,248));root.setPadding(dp(12),dp(12),dp(12),dp(12));
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());view.setPadding(bars.left+dp(12),bars.top+dp(12),bars.right+dp(12),bars.bottom+dp(12));return insets;});
        TextView title=new TextView(this);title.setText(getIntent().getStringExtra("title"));title.setTextColor(Color.rgb(29,41,53));title.setTextSize(18);title.setTypeface(null,1);title.setMaxLines(2);root.addView(title);
        imageView=new ImageView(this);imageView.setAdjustViewBounds(true);imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(imageView,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);Button previous=new Button(this),next=new Button(this);pageLabel=new TextView(this);pageLabel.setTextColor(Color.rgb(29,41,53));pageLabel.setGravity(Gravity.CENTER);pageLabel.setPadding(dp(12),0,dp(12),0);
        previous.setText("‹ Previous");next.setText("Next ›");controls.addView(previous);controls.addView(pageLabel);controls.addView(next);root.addView(controls);
        previous.setOnClickListener(v->{if(pageIndex>0){pageIndex--;renderPdf();}});next.setOnClickListener(v->{if(renderer!=null&&pageIndex+1<renderer.getPageCount()){pageIndex++;renderPdf();}});
        setContentView(root);
        try{File file=DocumentStorage.resolve(this,getIntent().getStringExtra("path"));String mime=getIntent().getStringExtra("mime");
            if("application/pdf".equals(mime)){descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);renderer=new PdfRenderer(descriptor);renderPdf();}
            else{BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=2;Bitmap image=BitmapFactory.decodeFile(file.getAbsolutePath(),options);if(image==null)throw new IllegalStateException();imageView.setImageBitmap(image);pageLabel.setVisibility(View.GONE);previous.setVisibility(View.GONE);next.setVisibility(View.GONE);}
        }catch(Exception error){Toast.makeText(this,"Could not show this document.",Toast.LENGTH_LONG).show();finish();}
    }
    private void renderPdf(){if(renderer==null)return;try(PdfRenderer.Page page=renderer.openPage(pageIndex)){
        int width=Math.min(2200,page.getWidth()*2),height=Math.max(1,(int)(width*(page.getHeight()/(float)page.getWidth())));
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);imageView.setImageBitmap(bitmap);pageLabel.setText((pageIndex+1)+" / "+renderer.getPageCount());
    }catch(Exception e){Toast.makeText(this,"Could not render this PDF page.",Toast.LENGTH_SHORT).show();}}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    @Override protected void onDestroy(){super.onDestroy();try{if(renderer!=null)renderer.close();if(descriptor!=null)descriptor.close();}catch(Exception ignored){}}
}
