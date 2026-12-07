import * as THREE from 'three'
import type { EarthGroupResult } from '@/platform/iam/auth/components/earth/Earth3D/three/types'

/**
 * 地球贴图已从 src/static 迁至 src/assets，仅进入 H5 构建产物；
 * 小程序/App 使用 Canvas 2D 地球，不会打包这些纹理。
 * 如需彻底移出站点，可配置 VITE_EARTH_TEXTURE_BASE 指向 CDN/OSS 目录。
 */
const LOCAL_TEXTURES = {
  earth: new URL('../../../../../../../assets/earth/earth_atmos_1024.jpg', import.meta.url).href,
  normal: new URL('../../../../../../../assets/earth/earth_normal_1024.jpg', import.meta.url).href,
  lights: new URL('../../../../../../../assets/earth/earth_lights_1024.jpg', import.meta.url).href,
}

const CDN_BASE = import.meta.env.VITE_EARTH_TEXTURE_BASE

function textureUrl(local: string, fileName: string): string {
  if (!CDN_BASE) return local
  return `${CDN_BASE.replace(/\/+$/, '')}/${fileName}`
}

const TEXTURES = {
  earth: textureUrl(LOCAL_TEXTURES.earth, 'earth_atmos_1024.jpg'),
  normal: textureUrl(LOCAL_TEXTURES.normal, 'earth_normal_1024.jpg'),
  lights: textureUrl(LOCAL_TEXTURES.lights, 'earth_lights_1024.jpg'),
}

export interface EarthCreateOptions {
  vivid?: boolean
  /** 移动端降低细分以节省 GPU */
  segments?: number
}

export function createEarthGroup(radius = 5, options: EarthCreateOptions = {}): EarthGroupResult {
  const vivid = options.vivid ?? false
  const segments = options.segments ?? 96
  const group = new THREE.Group()
  const loader = new THREE.TextureLoader()

  const geometry = new THREE.SphereGeometry(radius, segments, segments)

  const earthTexture = loader.load(TEXTURES.earth)
  const normalTexture = loader.load(TEXTURES.normal)
  const lightsTexture = loader.load(TEXTURES.lights)

  earthTexture.colorSpace = THREE.SRGBColorSpace
  lightsTexture.colorSpace = THREE.SRGBColorSpace

  const material = new THREE.MeshStandardMaterial({
    map: earthTexture,
    normalMap: normalTexture,
    emissiveMap: lightsTexture,
    emissive: new THREE.Color(vivid ? 0x66aaff : 0x4488ff),
    emissiveIntensity: vivid ? 0.95 : 0.55,
    color: new THREE.Color(vivid ? 0x303848 : 0x1a1a28),
    roughness: vivid ? 0.78 : 0.85,
    metalness: 0.12,
  })

  const earth = new THREE.Mesh(geometry, material)
  group.add(earth)

  return { group, earth, material, radius }
}
