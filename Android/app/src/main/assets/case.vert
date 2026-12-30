uniform vec3 rightAxis;
uniform vec3 upAxis;
uniform vec3 towardsEye;
uniform vec2 origin;
uniform vec2 scale;
attribute vec3 vertex;
attribute vec3 normal;
attribute vec3 texMaterial;
varying vec3 world;
varying vec3 normalVec;
varying vec3 layer;
void main(){
    layer = texMaterial;
    world = vertex;
    normalVec = normal;
    if(texMaterial.z < -.5) {
        gl_Position=vec4(vertex.xy, .998, 1.);
    } else {
        vec2 xy=vec2(dot(vertex,rightAxis), dot(vertex,upAxis));
        float z=dot(vertex,towardsEye);
        float w=1.0-z/735.;
        gl_Position=vec4((xy-origin*w)*scale,-z/260.,w);
    }
}
