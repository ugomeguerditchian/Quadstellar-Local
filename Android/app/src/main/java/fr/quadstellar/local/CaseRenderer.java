package fr.quadstellar.local;

import android.content.res.AssetManager;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import java.io.*;
import java.nio.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

/** Contexte GLES privé de la vue. Utilisé uniquement sur son fil de rendu. */
final class CaseRenderer {
    private EGLDisplay display=EGL_NO_DISPLAY;
    private EGLContext context=EGL_NO_CONTEXT;
    private EGLSurface surface=EGL_NO_SURFACE;
    private int program, count, buffer, colors;
    private int rightLoc, upLoc, dirLoc, originLoc, scaleLoc;
    private final ByteBuffer leds=ByteBuffer.allocateDirect(6*16*4);
    private final float[] mesh=CaseMesh.MODEL;
    private final float[] cam=new float[13];

    private EGLConfig config(boolean msaa) {
        int[] attr={EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,
                EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,
                EGL_DEPTH_SIZE,16,EGL_SAMPLE_BUFFERS,msaa?1:0,EGL_SAMPLES,msaa?4:0,EGL_NONE};
        EGLConfig[] choices=new EGLConfig[1];
        int[] n=new int[1];
        return eglChooseConfig(display,attr,0,choices,0,1,n,0)&&n[0]>0?choices[0]:null;
    }

    private int compile(AssetManager assets,int type,String file) throws IOException {
        StringBuilder text=new StringBuilder();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(assets.open(file),"UTF-8"))) {
            String line; while((line=reader.readLine())!=null) text.append(line).append('\n');
        }
        int shader=glCreateShader(type);
        glShaderSource(shader,text.toString());
        glCompileShader(shader);
        int[] ok=new int[1];
        glGetShaderiv(shader,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0) throw new IOException(glGetShaderInfoLog(shader));
        return shader;
    }

    void open(SurfaceTexture target,AssetManager assets) throws IOException {
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
        if(display==EGL_NO_DISPLAY || !eglInitialize(display,new int[2],0,new int[2],0)) throw new IOException("EGL");
        EGLConfig cfg=config(true);
        if(cfg==null) cfg=config(false);
        if(cfg==null) throw new IOException("Configuration EGL");
        context=eglCreateContext(display,cfg,EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
        surface=eglCreateWindowSurface(display,cfg,target,new int[]{EGL_NONE},0);
        if(surface==EGL_NO_SURFACE || !eglMakeCurrent(display,surface,surface,context)) throw new IOException("Surface EGL");
        program=glCreateProgram();
        int vert=compile(assets,GL_VERTEX_SHADER,"case.vert");
        int frag=compile(assets,GL_FRAGMENT_SHADER,"case.frag");
        glAttachShader(program,vert); glAttachShader(program,frag);
        glBindAttribLocation(program,0,"vertex"); glBindAttribLocation(program,1,"normal");
        glBindAttribLocation(program,2,"texMaterial"); glLinkProgram(program);
        int[] ids=new int[1]; glGetProgramiv(program,GL_LINK_STATUS,ids,0);
        if(ids[0]==0) throw new IOException(glGetProgramInfoLog(program));
        glDeleteShader(vert); glDeleteShader(frag);
        glUseProgram(program);
        rightLoc=glGetUniformLocation(program,"rightAxis");
        upLoc=glGetUniformLocation(program,"upAxis");
        dirLoc=glGetUniformLocation(program,"towardsEye");
        originLoc=glGetUniformLocation(program,"origin");
        scaleLoc=glGetUniformLocation(program,"scale");
        int stride=CaseMesh.STRIDE;
        count=mesh.length/stride;
        FloatBuffer vb=ByteBuffer.allocateDirect(4*(mesh.length+6*stride)).order(ByteOrder.nativeOrder()).asFloatBuffer();
        vb.put(mesh);
        for(int[] pt:new int[][]{{-1,-1},{1,-1},{1,1},{1,1},{-1,1},{-1,-1}}) {
            vb.put(new float[]{pt[0],pt[1],0,0,0,1,0,0,-1});
        }
        vb.position(0);
        glGenBuffers(1,ids,0); buffer=ids[0]; glBindBuffer(GL_ARRAY_BUFFER,buffer);
        glBufferData(GL_ARRAY_BUFFER,vb.capacity()*4,vb,GL_STATIC_DRAW);
        for(int attr=0;attr<3;attr++) {
            glEnableVertexAttribArray(attr); glVertexAttribPointer(attr,3,GL_FLOAT,false,stride*4,attr*12);
        }
        glGenTextures(1,ids,0); colors=ids[0]; glBindTexture(GL_TEXTURE_2D,colors);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,16,6,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        glUniform1i(glGetUniformLocation(program,"strips"),0);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        if(glGetError()!=GL_NO_ERROR) throw new IOException("Initialisation OpenGL");
    }

    void draw(int width,int height,float yaw,float pitch,LightProfiles.Scene s,double phase) throws IOException {
        if(width<1||height<1) return;
        leds.position(0);
        for(int z=0;z<6;z++) for(int p=0;p<16;p++) {
            int color=PreviewLight.color(s,z,p/15f,phase);
            leds.put((byte)(color>>16)).put((byte)(color>>8)).put((byte)color).put((byte)255);
        }
        leds.position(0);
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,16,6,GL_RGBA,GL_UNSIGNED_BYTE,leds);
        OrbitCamera.frame(mesh,yaw,pitch,width,height,cam);
        glUniform3fv(rightLoc,1,cam,0); glUniform3fv(upLoc,1,cam,3); glUniform3fv(dirLoc,1,cam,6);
        glUniform2fv(originLoc,1,cam,9); glUniform2fv(scaleLoc,1,cam,11);
        glViewport(0,0,width,height);
        glClearColor(11/255f,17/255f,25/255f,1);
        glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        glDrawArrays(GL_TRIANGLES,0,count+6);
        if(!eglSwapBuffers(display,surface)) throw new IOException("Présentation EGL");
    }

    void close() {
        if(display==EGL_NO_DISPLAY) return;
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
        if(surface!=EGL_NO_SURFACE) eglDestroySurface(display,surface);
        if(context!=EGL_NO_CONTEXT) eglDestroyContext(display,context);
        eglTerminate(display); eglReleaseThread();
        display=EGL_NO_DISPLAY;
    }
}
