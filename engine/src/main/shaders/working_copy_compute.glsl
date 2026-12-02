#version 310 es
precision highp float;
precision highp int;

layout(local_size_x = 8, local_size_y = 8) in;

UNIFORMS_BEGIN(WorkingCopyParameters)
  UNIFORM(ivec2, sourceSlotOrigin)
  UNIFORM(ivec2, targetOrigin)
  UNIFORM(ivec2, canvasLimit)
  UNIFORM(int, hasSource)
UNIFORMS_END

layout(binding = 1) uniform highp sampler2D sourcePage;

layout(r32ui, STORAGE_BINDING(0)) writeonly uniform highp uimage2D working;

void main() {
  ivec2 local = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(local, canvasLimit))) {
    return;
  }
  vec4 color = hasSource != 0 ? texelFetch(sourcePage, sourceSlotOrigin + local, 0) : vec4(0.0);
  ivec2 pixel = targetOrigin + local;
#ifdef WORKING_HALF
  imageStore(working, ivec2(pixel.x * 2, pixel.y), uvec4(packHalf2x16(color.rg), 0u, 0u, 0u));
  imageStore(working, ivec2(pixel.x * 2 + 1, pixel.y), uvec4(packHalf2x16(color.ba), 0u, 0u, 0u));
#else
  imageStore(working, pixel, uvec4(packUnorm4x8(color), 0u, 0u, 0u));
#endif
}
