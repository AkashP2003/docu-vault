package com.docuvault;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

/** Simple on-device crop review for a camera scan, with image or PDF output. */
public class CropActivity extends Activity {
    private Bitmap bitmap;
    private CropView cropView;
    private File source;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        String relative=getIntent().getStringExtra("path");
        if(relative==null){finish();return;}
        source=new File(getFilesDir(),relative);
        bitmap=decodeScaled(source);
        if(bitmap==null){toast("Could not read the captured image.");finish();return;}

        getWindow().setStatusBarColor(ContextCompat.getColor(this,R.color.canvas));getWindow().setNavigationBarColor(ContextCompat.getColor(this,R.color.surface));
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(ContextCompat.getColor(this,R.color.canvas));
        TextView heading=new TextView(this);heading.setText("Crop your scan");heading.setTextColor(ContextCompat.getColor(this,R.color.ink));heading.setTextSize(22);heading.setTypeface(null,1);heading.setPadding(dp(20),dp(20),dp(20),dp(8));root.addView(heading);
        TextView hint=new TextView(this);hint.setText("Drag the corners to choose what to keep.");hint.setTextColor(ContextCompat.getColor(this,R.color.muted));hint.setPadding(dp(20),0,dp(20),dp(10));root.addView(hint);
        cropView=new CropView();root.addView(cropView,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout buttons=new LinearLayout(this);buttons.setPadding(dp(12),dp(8),dp(12),dp(16));
        MaterialButton image=button("Save image");MaterialButton pdf=button("Save as PDF");
        buttons.addView(image,new LinearLayout.LayoutParams(0,dp(54),1));buttons.addView(pdf,new LinearLayout.LayoutParams(0,dp(54),1));
        root.addView(buttons);setContentView(root);
        image.setOnClickListener(v->save(false));pdf.setOnClickListener(v->save(true));
    }

    private Bitmap decodeScaled(File file){
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),bounds);
        int sample=1;while(bounds.outWidth/sample>2600||bounds.outHeight/sample>2600)sample*=2;
        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=sample;return BitmapFactory.decodeFile(file.getAbsolutePath(),options);
    }

    private void save(boolean asPdf){
        try{
            Bitmap cropped=cropView.crop();
            File directory=new File(getFilesDir(),"documents");if(!directory.exists()&&!directory.mkdirs())throw new IllegalStateException();
            String extension=asPdf?"pdf":"jpg";File output=new File(directory,"scan_"+UUID.randomUUID()+"."+extension);
            if(asPdf){
                PdfDocument pdf=new PdfDocument();PdfDocument.PageInfo info=new PdfDocument.PageInfo.Builder(cropped.getWidth(),cropped.getHeight(),1).create();
                PdfDocument.Page page=pdf.startPage(info);page.getCanvas().drawBitmap(cropped,0,0,null);pdf.finishPage(page);
                try(FileOutputStream stream=new FileOutputStream(output)){pdf.writeTo(stream);stream.getFD().sync();}finally{pdf.close();}
            }else try(FileOutputStream stream=new FileOutputStream(output)){cropped.compress(Bitmap.CompressFormat.JPEG,94,stream);stream.getFD().sync();}
            cropped.recycle();
            setResult(RESULT_OK,getIntent().putExtra("path","documents/"+output.getName()).putExtra("mime",asPdf?"application/pdf":"image/jpeg"));
            finish();
        }catch(Exception error){toast("Could not save the scan. Try again.");}
    }

    private MaterialButton button(String label){MaterialButton b=new MaterialButton(this);b.setText(label);b.setTextSize(13);b.setAllCaps(false);b.setCornerRadius(dp(14));b.setMinHeight(dp(50));return b;}
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}

    private class CropView extends View{
        private final Paint imagePaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final Paint shade=new Paint(Paint.ANTI_ALIAS_FLAG);private final Paint border=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF imageRect=new RectF();private final RectF selection=new RectF();private int dragCorner=-1;
        CropView(){super(CropActivity.this);shade.setColor(0x99000000);border.setColor(ContextCompat.getColor(CropActivity.this,R.color.teal));border.setStyle(Paint.Style.STROKE);border.setStrokeWidth(dp(2));setBackgroundColor(ContextCompat.getColor(CropActivity.this,R.color.surface_variant));setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);if(bitmap==null)return;
            float scale=Math.min(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight());
            float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale,left=(getWidth()-w)/2f,top=(getHeight()-h)/2f;
            imageRect.set(left,top,left+w,top+h);canvas.drawBitmap(bitmap,null,imageRect,imagePaint);
            if(selection.isEmpty())selection.set(imageRect.left+imageRect.width()*.05f,imageRect.top+imageRect.height()*.05f,imageRect.right-imageRect.width()*.05f,imageRect.bottom-imageRect.height()*.05f);
            canvas.save();canvas.clipRect(imageRect);canvas.drawRect(imageRect,shade);canvas.drawBitmap(bitmap,null,imageRect,imagePaint);
            float sx=bitmap.getWidth()/imageRect.width(),sy=bitmap.getHeight()/imageRect.height();android.graphics.Rect sourceRect=new android.graphics.Rect(Math.round((selection.left-imageRect.left)*sx),Math.round((selection.top-imageRect.top)*sy),Math.round((selection.right-imageRect.left)*sx),Math.round((selection.bottom-imageRect.top)*sy));
            canvas.drawBitmap(bitmap,sourceRect,selection,imagePaint);canvas.restore();canvas.drawRect(selection,border);
            float handle=dp(7);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.WHITE);
            canvas.drawCircle(selection.left,selection.top,handle,p);canvas.drawCircle(selection.right,selection.top,handle,p);canvas.drawCircle(selection.left,selection.bottom,handle,p);canvas.drawCircle(selection.right,selection.bottom,handle,p);
        }
        @Override public boolean onTouchEvent(MotionEvent event){switch(event.getAction()){
            case MotionEvent.ACTION_DOWN:dragCorner=nearestCorner(event.getX(),event.getY());return true;
            case MotionEvent.ACTION_MOVE:
                float x=Math.max(imageRect.left,Math.min(imageRect.right,event.getX()));float y=Math.max(imageRect.top,Math.min(imageRect.bottom,event.getY()));float min=dp(32);
                if(dragCorner==0){selection.left=Math.min(x,selection.right-min);selection.top=Math.min(y,selection.bottom-min);}
                else if(dragCorner==1){selection.right=Math.max(x,selection.left+min);selection.top=Math.min(y,selection.bottom-min);}
                else if(dragCorner==2){selection.left=Math.min(x,selection.right-min);selection.bottom=Math.max(y,selection.top+min);}
                else {selection.right=Math.max(x,selection.left+min);selection.bottom=Math.max(y,selection.top+min);}
                invalidate();return true;
            case MotionEvent.ACTION_UP:dragCorner=-1;return true;
            default:return true;
        }}
        private int nearestCorner(float x,float y){float[][] points={{selection.left,selection.top},{selection.right,selection.top},{selection.left,selection.bottom},{selection.right,selection.bottom}};int nearest=0;float distance=Float.MAX_VALUE;for(int i=0;i<points.length;i++){float dx=x-points[i][0],dy=y-points[i][1],d=dx*dx+dy*dy;if(d<distance){distance=d;nearest=i;}}return nearest;}
        Bitmap crop(){
            if(imageRect.isEmpty()||selection.isEmpty())return bitmap.copy(Bitmap.Config.ARGB_8888,false);
            float sx=bitmap.getWidth()/imageRect.width(),sy=bitmap.getHeight()/imageRect.height();
            int left=Math.max(0,Math.round((selection.left-imageRect.left)*sx)),top=Math.max(0,Math.round((selection.top-imageRect.top)*sy));
            int right=Math.min(bitmap.getWidth(),Math.round((selection.right-imageRect.left)*sx)),bottom=Math.min(bitmap.getHeight(),Math.round((selection.bottom-imageRect.top)*sy));
            return Bitmap.createBitmap(bitmap,left,top,Math.max(1,right-left),Math.max(1,bottom-top));
        }
    }
    @Override protected void onDestroy(){super.onDestroy();if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();}
}
