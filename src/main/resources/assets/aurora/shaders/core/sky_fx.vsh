#version 330
#ifdef VULKAN // 26.3+ compiles to SPIR-V, which needs explicit locations (matching vanilla's)
#extension GL_ARB_separate_shader_objects : require
#define LOC(n) layout(location = n)
#else
#define LOC(n)
#endif

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Ciel procedural : la position sur la sphere donne la direction de vue ; UV0 = (temps, ambiance).
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;

LOC(0) out vec3 skyDir;
LOC(1) out vec2 params;
LOC(2) out vec4 tint;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    skyDir = Position;
    params = UV0;
    tint = Color;
}
