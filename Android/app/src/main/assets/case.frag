#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec3 towardsEye;
uniform vec3 upAxis;
uniform vec3 rightAxis;
uniform vec2 scale;
uniform vec2 origin;
uniform sampler2D strips;
varying vec3 world;
varying vec3 normalVec;
varying vec3 layer;

vec3 lightAt(float zone, float t) {
    return texture2D(strips, vec2((.5+clamp(t,0.,1.)*15.)/16.,(zone+.5)/6.)).rgb;
}
float soft(float t) { return exp(-t*t); }
float peak(vec3 c) { return max(max(c.x,c.y),c.z); }
vec2 project(vec3 p) {
    return (vec2(dot(p,rightAxis),dot(p,upAxis))/(1.-dot(p,towardsEye)/735.)-origin)*scale;
}
float vignette(vec2 st) {
    return (1.-smoothstep(.72,1.,abs(st.x)))*(1.-smoothstep(.72,1.,abs(st.y)));
}
vec3 environment(vec2 st) {
    vec2 p=st/scale;
    vec3 bg=vec3(11.,17.,25.)/255.;
    float fade=vignette(st);
    vec3 sky=vec3(.092,.123,.155)*exp(-dot(p,p)*.000044);
    vec2 q=(st-project(vec3(0.,-101.,0.)))/scale;
    float ground=soft(q.x/130.)*soft(q.y/32.);
    vec2 front=(st-project(vec3(0.,0.,105.)))/scale;
    sky+=lightAt(4.,.5)*.11*exp(-dot(front,front)*.00012);
    sky+=ground*(vec3(.065,.085,.12)+.042*lightAt(2.,.7));
    vec3 base=bg+sky*fade;
    float contact=soft(q.x/104.)*soft(q.y/16.);
    return base*(1.-fade*clamp(ground*.64+contact*.60,0.,.94));
}
void main() {
    float m=layer.z;
    vec2 uv=layer.xy;
    vec3 p=world;
    if(m<0.) {gl_FragColor=vec4(environment(p.xy),1.); return;}
    vec3 V=normalize(735.*towardsEye-p);
    vec3 N=normalize(normalVec);
    if(dot(V,N)<0.) N=-N;
    vec3 R=reflect(-V,N);
    float rim=pow(1.-clamp(dot(N,V),0.,1.),3.);
    vec2 r=vec2(dot(R,rightAxis),dot(R,upAxis));
    vec2 xy=vec2(dot(p,rightAxis),dot(p,upAxis));
    float high=clamp(N.y*.5+.5,0.,1.);
    float key=clamp(dot(N,normalize(vec3(-.6,.87,.55))),0.,1.);
    float diffuse=.28+.38*high+.43*key;
    float line=.88*r.x-.50*r.y+.0035*xy.x;
    float softbox=soft((line-.45)*3.2)+.55*soft((line+.83)*4.7);
    float streak=soft((line-.67)*19.)*.20+soft((line+.65)*28.)*.14;
    float topLight=soft((r.y-.72)*4.3);
    vec3 steel=vec3(.86,.923,1.);
    vec3 paint=vec3(.174,.197,.235);
    vec3 mat=paint*diffuse;
    float ax=abs(p.x), ay=abs(p.y);
    float nearCenter=min(ax,ay);
    float along=max(ax,ay);
    float zone=ay>=ax ? (p.y>0.?0.:2.):(p.x>0.?1.:3.);
    float t=(along-20.)/36.;
    vec3 strip=lightAt(zone,t);
    float groove=smoothstep(1.,23.,nearCenter);
    float vShadow=mix(.50,1.,groove);
    float occlusion=1.-.40*soft((p.z-69.)/3.)-.38*soft((p.z+98.)/3.);
    float glint=softbox*.21+streak+topLight*.12+rim*.18;
    if(m<.5) {
        mat=mat*.70+steel*glint*.25;
    } else if(m<1.5) {
        // Verre fumé. Le reflet des panneaux de studio se déplace avec la caméra.
        float g=.6*line+.004*xy.x-.0015*xy.y;
        float reflection=.23*soft((g-.38)*2.1)+.09*soft((g+.52)*3.2)+.07*topLight;
        reflection+=.055*smoothstep(-.36,-.35,g)*(1.-smoothstep(-.35,.15,g));
        reflection+=.042*smoothstep(.22,.235,g)*(1.-smoothstep(.23,.45,g));
        mat=vec3(.036,.042,.063)+steel*(reflection+.024*high+.21*rim+.047*soft((xy.x-90.)*.023));
        mat*=.78+.22*smoothstep(-85.,80.,p.y);
    } else if(m<2.5) {
        mat=mat*1.30+steel*(glint+.06);
    } else if(m<3.5 || (m>6.5 && m<7.5)) {
        bool grille=m>6.5 || (uv.x>.08 && uv.x<.92 && uv.y>.1 && uv.y<.76);
        if(grille) {
            vec2 grid=m>6.5?p.xy/4.2:vec2(uv.x*6.,uv.y*40.);
            grid.x+=.5*mod(floor(grid.y),2.);
            float holes=smoothstep(.27,.44,length(fract(grid)-.5));
            mat=mat*(.26+.73*holes)+.043*glint;

        } else mat+=steel*glint*.40;
    } else if(m<4.5) {
        mat=vec3(.032,.042,.054)*diffuse;
    } else if(m<5.5) {
        float grain=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711,.005837))));
        mat=mat*(.96+.27*uv.y)+steel*(.073*softbox+.11*topLight+.16*rim+.69*streak+.022*(grain-.5));
    } else if(m<6.5) {
        mat=mat*1.85+steel*(glint*1.5+.09);
    } else if(m<8.5) {
        float d=min(min(uv.x,1.-uv.x),min(uv.y,1.-uv.y)*2.45);
        float gloss=soft((line-.08)*2.8);
        float cut=uv.x+uv.y*1.88;
        vec3 inside=vec3(.035,.05,.068);
        float beam=.052*smoothstep(.01,.02,uv.x)*(1.-smoothstep(.12,.67,uv.x));
        beam+=.04*step(.91,cut)*soft((cut-.91)*2.4);
        beam+=.065*step(1.86,cut)*soft((cut-1.86)*2.1);
        mat=inside+steel*(gloss*.10+beam+topLight*.065+rim*.15);
        if(d<.045) mat=vec3(.039,.048,.060);
        if(d<.016) mat=steel*(.21+glint);
        if(length((vec2(min(uv.x,1.-uv.x),min(uv.y,1.-uv.y))-.062)*vec2(1.,2.55))<.027) mat=steel*(.26+glint);
    } else if(m<9.5) {
        mat=vec3(.048,.06,.085)+steel*(.14*glint);
    } else if(m<15.5) {
        // Couleurs émissives. L'intensité du centre reste proportionnelle à celle de la LED.
        vec3 led=lightAt(floor(m+.5)-10.,m<13.5?t:.5);
        // Le bas du diffuseur central est à l’ombre de l’écusson.
        if(m>13.5 && m<14.5) led*=mix(.45,1.04,smoothstep(-7.,6.,p.y));
        if(m>14.5) led*=1.13;
        float power=peak(led);
        mat=vec3(.065,.08,.102)*(1.-power)+1.18*led+.11*power*power;
        gl_FragColor=vec4(mat,1.);
        return;
    } else mat=vec3(.04,.13,.29);
    if(m<8.5) mat*=occlusion*vShadow;
    // Réflexions locales des branches, du losange et de la lumière arrière.
    if(p.z>60.) {
        vec2 ds=vec2(nearCenter,max(0.,abs(along-38.)-18.));
        float distanceBand=length(ds);
        float depthFade=smoothstep(65.,101.,p.z);
        float halo=(.51*exp(-distanceBand*.25)+.14*exp(-distanceBand*.069));
        float diamond=abs(ax+ay-18.);
        mat+=strip*depthFade*halo+lightAt(4.,.5)*.28*exp(-diamond*.36);
        mat+=lightAt(5.,.5)*.22*soft(length(p.xy)/8.);
    }

    gl_FragColor=vec4(mat,1.);
}
