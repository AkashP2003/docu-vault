package com.docuvault;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.docuvault.storage.DocumentStorage;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import java.io.File;

/** Shows private documents inside DocuVault with theme-aware preview controls. */
public class DocumentPreviewActivity extends AppCompatActivity {
    private ImageView imageView;
    private TextView pageLabel;
    private MaterialButton previousButton,nextButton;
    private ParcelFileDescriptor descriptor;
    private PdfRenderer renderer;
    private int pageIndex;
    private String relativePath,mimeType,title,category;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        relativePath=getIntent().getStringExtra("path");
        mimeType=getIntent().getStringExtra("mime");
        title=getIntent().getStringExtra("title");
        category=getIntent().getStringExtra("category");
        if(relativePath==null){finish();return;}

        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(ContextCompat.getColor(this,R.color.canvas));
        getWindow().setNavigationBarColor(ContextCompat.getColor(this,R.color.surface));

        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(ContextCompat.getColor(this,R.color.canvas));
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());view.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(8),dp(6),dp(10),dp(10));
        MaterialButton back=new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);back.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_arrow_back));back.setContentDescription("Back to documents");back.setMinWidth(dp(48));back.setOnClickListener(v->finish());toolbar.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);TextView titleView=new TextView(this);titleView.setText(title==null?"Document":title);titleView.setTextColor(ContextCompat.getColor(this,R.color.ink));titleView.setTextSize(18);titleView.setTypeface(null,1);titleView.setMaxLines(2);labels.addView(titleView);
        if(category!=null&&!category.isEmpty()){TextView categoryView=new TextView(this);categoryView.setText(category);categoryView.setTextColor(ContextCompat.getColor(this,R.color.muted));categoryView.setTextSize(12);labels.addView(categoryView);}
        toolbar.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        MaterialButton share=new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);share.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_share));share.setContentDescription("Share document");share.setMinWidth(dp(48));share.setOnClickListener(v->shareDocument());toolbar.addView(share,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(toolbar);

        MaterialCardView previewCard=new MaterialCardView(this);previewCard.setCardBackgroundColor(ContextCompat.getColor(this,R.color.surface));previewCard.setStrokeColor(ContextCompat.getColor(this,R.color.line));previewCard.setStrokeWidth(dp(1));previewCard.setRadius(dp(18));previewCard.setCardElevation(0);
        imageView=new ImageView(this);imageView.setAdjustViewBounds(true);imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);imageView.setBackgroundColor(ContextCompat.getColor(this,R.color.surface_variant));previewCard.addView(imageView,new MaterialCardView.LayoutParams(-1,-1));
        LinearLayout.LayoutParams previewLp=new LinearLayout.LayoutParams(-1,0,1);previewLp.setMargins(dp(12),dp(2),dp(12),dp(8));root.addView(previewCard,previewLp);

        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);controls.setPadding(dp(12),dp(6),dp(12),dp(10));
        previousButton=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);previousButton.setText("Previous");previousButton.setAllCaps(false);
        nextButton=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);nextButton.setText("Next");nextButton.setAllCaps(false);
        pageLabel=new TextView(this);pageLabel.setTextColor(ContextCompat.getColor(this,R.color.muted));pageLabel.setTextSize(13);pageLabel.setGravity(Gravity.CENTER);pageLabel.setPadding(dp(14),0,dp(14),0);
        controls.addView(previousButton);controls.addView(pageLabel,new LinearLayout.LayoutParams(-2,dp(48)));controls.addView(nextButton);root.addView(controls);
        previousButton.setOnClickListener(v->{if(pageIndex>0){pageIndex--;renderPdf();}});nextButton.setOnClickListener(v->{if(renderer!=null&&pageIndex+1<renderer.getPageCount()){pageIndex++;renderPdf();}});
        setContentView(root);
        try{File file=DocumentStorage.resolve(this,relativePath);
            if("application/pdf".equals(mimeType)){descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);renderer=new PdfRenderer(descriptor);renderPdf();}
            else{BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=2;Bitmap image=BitmapFactory.decodeFile(file.getAbsolutePath(),options);if(image==null)throw new IllegalStateException();imageView.setImageBitmap(image);pageLabel.setVisibility(View.GONE);previousButton.setVisibility(View.GONE);nextButton.setVisibility(View.GONE);}
        }catch(Exception error){Toast.makeText(this,"Could not show this document.",Toast.LENGTH_LONG).show();finish();}
    }

    private void shareDocument(){
        try{File file=DocumentStorage.resolve(this,relativePath);android.net.Uri uri=DocumentStorage.shareUri(this,file);android.content.Intent send=new android.content.Intent(android.content.Intent.ACTION_SEND).setType(mimeType==null?"*/*":mimeType).putExtra(android.content.Intent.EXTRA_STREAM,uri).putExtra(android.content.Intent.EXTRA_TEXT,title).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(android.content.Intent.createChooser(send,"Share document"));}
        catch(Exception error){Toast.makeText(this,"Could not share this document.",Toast.LENGTH_SHORT).show();}
    }
    private void renderPdf(){if(renderer==null)return;try(PdfRenderer.Page page=renderer.openPage(pageIndex)){
        int width=Math.min(2200,page.getWidth()*2),height=Math.max(1,(int)(width*(page.getHeight()/(float)page.getWidth())));Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);imageView.setImageBitmap(bitmap);pageLabel.setText((pageIndex+1)+" / "+renderer.getPageCount());previousButton.setEnabled(pageIndex>0);nextButton.setEnabled(pageIndex+1<renderer.getPageCount());
    }catch(Exception error){Toast.makeText(this,"Could not render this PDF page.",Toast.LENGTH_SHORT).show();}}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    @Override protected void onDestroy(){super.onDestroy();try{if(renderer!=null)renderer.close();if(descriptor!=null)descriptor.close();}catch(Exception ignored){}}
}
