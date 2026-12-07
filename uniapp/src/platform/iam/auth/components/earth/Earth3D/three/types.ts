export interface LatLng {
  lat: number
  lng: number
}

export interface Position3D {
  x: number
  y: number
  z: number
}

/* eslint-disable @typescript-eslint/no-explicit-any -- three@0.187 未内置类型声明，避免引入 @types/three 与多端编译产生版本冲突 */
/** Three.js 对象在移动端仅 H5 使用，类型以 any 规避第三方库缺失声明 */
export interface EarthGroupResult {
  group: any
  earth: any
  material: any
  radius: number
}

export interface GlowMeshResult {
  glowMesh: any
  glowMaterial: any
  update: () => void
}
