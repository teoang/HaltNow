// The four monsters in 3D. One unit is about half a monster; feet stand on y = 0 and the face looks at +z.
import * as T from './vendor/three.js'

const INK = 0x141a12
const { lerp, clamp, damp } = T.MathUtils
export const clay = (color, more = {}) => new T.MeshStandardMaterial({ color, roughness: .58, metalness: 0, ...more })
const ink = clay(INK, { roughness: .35 })
const white = clay(0xffffff, { roughness: .25 })
export const mesh = (geo, mat, x = 0, y = 0, z = 0, shadow = true) => {
  const m = new T.Mesh(geo, mat)
  m.position.set(x, y, z)
  m.castShadow = shadow
  m.receiveShadow = shadow
  return m
}
const cap = (r, a) => new T.SphereGeometry(r, 32, 14, 0, Math.PI * 2, 0, a).rotateX(Math.PI / 2)
const tube = (pts, r) => new T.TubeGeometry(new T.CatmullRomCurve3(pts.map(p => new T.Vector3(...p))), 20, r, 10)

function eye(r, lidMat, lens) {
  const g = new T.Group(), ball = new T.Group()
  ball.add(mesh(new T.SphereGeometry(r, 32, 24), lens ? ink : white, 0, 0, 0, false))
  if (lens) {
    ball.add(mesh(cap(r * 1.01, .82), clay(lens.ring)), mesh(cap(r * 1.02, .52), clay(lens.glow, { emissive: lens.glow, emissiveIntensity: .55 })), mesh(cap(r * 1.03, .2), clay(0xffffff, { emissive: 0xffffff, emissiveIntensity: .6 })))
  } else {
    const spark = mesh(cap(r * 1.03, .2), clay(0xffffff, { emissive: 0xffffff, emissiveIntensity: .5 }), 0, 0, 0, false)
    spark.rotation.set(-.32, .3, 0)
    ball.add(mesh(cap(r * 1.01, .72), ink, 0, 0, 0, false), spark)
  }
  const lid = mesh(new T.SphereGeometry(r * 1.09, 32, 14, 0, Math.PI * 2, 0, Math.PI / 2), lidMat, 0, 0, 0, false)
  lid.add(mesh(new T.TorusGeometry(r * 1.09, r * .06, 8, 40).rotateX(Math.PI / 2), ink, 0, 0, 0, false))
  g.add(ball, lid)
  return Object.assign(g, { ball, lid })
}

function mouths(w, teeth) {
  const g = new T.Group()
  const smile = mesh(new T.TorusGeometry(w, .035, 8, 24, Math.PI * .7).rotateZ(Math.PI * 1.15), ink, 0, w * .8, 0, false)
  const flat = mesh(new T.TorusGeometry(w * 4, .035, 8, 24, Math.PI * .12).rotateZ(Math.PI * .44), ink, 0, -w * 4, 0, false)
  const oh = mesh(new T.SphereGeometry(.07, 16, 12), ink, 0, 0, 0, false)
  const s = new T.Shape()
  s.moveTo(-w, 0); s.lineTo(w, 0); s.bezierCurveTo(w, -w * 1.35, -w, -w * 1.35, -w, 0)
  const open = new T.Group()
  open.add(mesh(new T.ExtrudeGeometry(s, { depth: .05, bevelSize: .03, bevelThickness: .03, bevelSegments: 3, curveSegments: 20 }), ink, 0, .06, -.03, false))
  open.add(mesh(new T.SphereGeometry(w * .5, 16, 10), clay(0xe07a6a), 0, -w * .62, .02, false))
  open.children[1].scale.set(1, .5, .5)
  if (teeth) for (const x of [-.09, .1]) {
    const t = mesh(new T.ConeGeometry(.055, .13, 10).rotateX(Math.PI), white, x, 0, .07, false)
    open.add(t)
    if (x > 0) smile.add(mesh(new T.ConeGeometry(.045, .11, 10).rotateX(Math.PI), white, .06, -w - .03, .03, false))
  }
  g.add(smile, flat, oh, open)
  return Object.assign(g, { smile, flat, oh, open })
}

const TONES = {
  blob: [0x7dbd75, 0x457e3d], fuzz: [0x4f9a57, 0x2b6b35], hal: [0xa9bfa5, 0x5b7659], mochi: [0xb4e2a9, 0x6ba565],
}

export class Monster {
  constructor(kind) {
    const [body, dark] = TONES[kind], b = clay(body), d = clay(dark)
    this.kind = kind
    this.root = new T.Group()
    this.body = new T.Group() // squashes and leans
    this.root.add(this.body)
    this.eyes = []; this.feet = []; this.arms = []
    const foot = (x, z = .2) => {
      const f = mesh(new T.SphereGeometry(.24, 20, 14), d, x, .11, z)
      f.scale.set(1, .5, 1.25); f.userData = { x, z }
      this.feet.push(f); this.root.add(f)
    }
    const arm = (x, y, geo, mat) => {
      const a = new T.Group()
      a.position.set(x, y, 0); a.add(mesh(geo, mat)); a.userData.side = Math.sign(x)
      this.arms.push(a); this.body.add(a)
    }
    const addEye = (x, y, z, r, yaw = 0, lens) => {
      const e = eye(r, d, lens)
      e.position.set(x, y, z); e.rotation.y = yaw
      this.eyes.push(e); this.body.add(e)
    }
    const cheeks = (x, y, z, yaw) => [-1, 1].forEach(s => {
      const c = mesh(new T.CircleGeometry(.11, 20), clay(dark, { transparent: true, opacity: .4 }), s * x, y, z, false)
      c.scale.y = .62; c.rotation.y = s * yaw; this.body.add(c)
    })
    if (kind === 'blob') {
      const pts = []
      for (let i = 0; i <= 30; i++) { const a = i / 30 * Math.PI / 2, t = Math.pow(Math.sin(a), .72); pts.push(new T.Vector2(.84 * Math.pow(Math.cos(a), .66) * (1 + .16 * (1 - t)) + .0001, .1 + 1.8 * t)) }
      const geo = new T.LatheGeometry(pts, 72), p = geo.attributes.position
      for (let i = 0; i < p.count; i++) {
        const y = p.getY(i), k = Math.max(0, 1 - y / .55), a = Math.atan2(p.getX(i), p.getZ(i))
        p.setY(i, y - .09 * k * Math.cos(a * 7)); p.setX(i, p.getX(i) * (1 + .05 * k * Math.cos(a * 7))); p.setZ(i, p.getZ(i) * (1 + .05 * k * Math.cos(a * 7)))
      }
      geo.computeVertexNormals()
      this.body.add(mesh(geo, clay(body, { side: T.DoubleSide })))
      addEye(0, 1.2, .5, .42)
      this.mouth = mouths(.17); this.mouth.position.set(0, .58, .95)
      cheeks(.52, .68, .8, .55)
      this.height = 1.95; this.radius = .9
    } else if (kind === 'fuzz') {
      foot(-.3); foot(.3)
      this.body.add(mesh(new T.SphereGeometry(.78, 32, 24), b, 0, .95, 0))
      const n = 210, hair = new T.InstancedMesh(new T.ConeGeometry(.12, .26, 7).translate(0, .08, 0), b, n), o = new T.Object3D()
      hair.castShadow = true
      for (let i = 0; i < n; i++) { // evenly spread tufts
        const y = 1 - 2 * (i + .5) / n, r = Math.sqrt(1 - y * y), a = i * 2.39996
        const v = new T.Vector3(r * Math.cos(a), y, r * Math.sin(a))
        const face = v.z > .55 && Math.abs(v.x) < .62 && v.y > -.55 && v.y < .5
        o.position.copy(v).multiplyScalar(.76).setY(.95 + v.y * .76)
        o.quaternion.setFromUnitVectors(new T.Vector3(0, 1, 0), v); o.scale.setScalar(face ? .001 : 1); o.updateMatrix(); hair.setMatrixAt(i, o.matrix)
      }
      this.body.add(hair)
      for (const [x, k] of [[-.14, -.3], [0, .06], [.15, .32]]) this.body.add(mesh(tube([[x, 1.65, 0], [x + k * .4, 1.95, .02], [x + k * 1.1, 2.08, .04]], .055), b))
      for (const s of [-1, 1]) arm(s * .74, .95, tube([[0, 0, 0], [s * .22, 0, .05], [s * .3, .26, .1]], .085), b)
      addEye(-.27, 1.13, .58, .29, -.2); addEye(.29, 1.09, .62, .23, .25)
      this.mouth = mouths(.17, true); this.mouth.position.set(0, .68, .8)
      cheeks(.5, .76, .7, .6)
      this.height = 1.8; this.radius = .85
    } else if (kind === 'hal') {
      foot(-.32, .15); foot(.32, .15)
      this.body.add(mesh(new T.RoundedBoxGeometry(1.5, 1.7, 1.15, 8, .42), b, 0, 1, 0))
      for (const s of [-1, 1]) arm(s * .74, 1, tube([[0, 0, 0], [s * .2, -.04, .04], [s * .24, -.32, .1]], .08), d)
      this.body.add(mesh(new T.TorusGeometry(.47, .1, 14, 48), d, 0, 1.16, .56))
      this.body.add(mesh(new T.CylinderGeometry(.46, .46, .1, 40).rotateX(Math.PI / 2), ink, 0, 1.16, .54, false))
      addEye(0, 1.16, .4, .43, 0, { ring: body, glow: 0xc9f5b8 })
      this.mouth = mouths(.13); this.mouth.position.set(0, .46, .6)
      this.height = 1.85; this.radius = .85
    } else {
      foot(-.42, .25); foot(.42, .25)
      const m = mesh(new T.SphereGeometry(1, 40, 28), b, 0, .68, 0); m.scale.set(1.04, .62, .86); this.body.add(m)
      for (const s of [-1, 1]) { this.body.add(mesh(new T.SphereGeometry(.34, 28, 20), b, s * .42, 1.24, .1)); addEye(s * .42, 1.27, .24, .24, s * .08) }
      this.mouth = mouths(.24); this.mouth.position.set(0, .62, .86)
      cheeks(.62, .66, .74, .6)
      this.height = 1.55; this.radius = 1
    }
    this.body.add(this.mouth)
    this.root.traverse(o => { if (o.isMesh) o.userData.monster = this })
    this.mood = 'calm'; this.lids = null; this.look = new T.Vector3(0, 1, 20)
    this.lid = -1; this.yaw = 0; this.phase = Math.random() * 9; this.last = null; this.gait = 0
    this.squash = 0; this.squashV = 0; this.air = null; this.chew = 0; this.blink = 1 + Math.random() * 4; this.reach = 0; this.free = false
  }
  get pos() { return this.root.position }
  bump(v = -5) { this.squashV += v }
  /** Jumps, to a place if one is given. */
  hop(height = 1, to, time = .55, done) {
    this.air = { t: 0, height, time, from: this.pos.clone(), to: to ? to.clone() : null, done }
    this.squashV += 3
  }
  eat() { this.chew = 1.3; this.squashV += 4 }
  poke() { if (!this.air) this.hop(.9); this.glad = 1.2 }
  /** Walks towards a point on the ground; true once there. */
  walk(x, z, dt, speed = 2.2) {
    const dx = x - this.pos.x, dz = z - this.pos.z, far = Math.hypot(dx, dz)
    if (far < .03 || this.air) return far < .1
    const k = Math.min(1, speed * dt / far)
    this.pos.x += dx * k; this.pos.z += dz * k
    return false
  }
  update(dt, time, quiet) {
    const mood = quiet ? 'sleep' : this.glad > 0 ? 'happy' : this.mood
    if (this.glad > 0) this.glad -= dt
    if (this.air) {
      const a = this.air
      a.t = Math.min(a.t + dt / a.time, 1)
      if (a.to) this.pos.lerpVectors(a.from, a.to, a.t)
      else this.pos.y = a.from.y
      this.pos.y += a.height * 4 * a.t * (1 - a.t)
      if (a.t === 1) { this.air = null; this.pos.y = a.to ? a.to.y : a.from.y; this.squashV -= 6; a.done?.() }
    }
    // a spring for everything soft
    this.squashV += (-this.squash * 190 - this.squashV * 11) * dt
    this.squash = clamp(this.squash + this.squashV * dt, -.45, .45)
    const sleepy = mood === 'sleep'
    const breathe = Math.sin(time * (sleepy ? 1.6 : 2.6) + this.phase * .1) * (sleepy ? .035 : .014)
    const sy = 1 + this.squash + breathe
    this.body.scale.set(1 / Math.sqrt(sy), sy, 1 / Math.sqrt(sy))
    // walking comes from how much it moved
    const p = this.pos
    if (!this.last) this.last = p.clone()
    const dx = p.x - this.last.x, dy = p.y - this.last.y, dz = p.z - this.last.z
    const scale = this.root.parent?.scale?.x * this.root.scale.x || 1
    const step = Math.min(Math.hypot(dx, this.free ? dy : 0, dz) / this.root.scale.x, .4)
    this.last.copy(p)
    this.gait = damp(this.gait, step / Math.max(dt, .001) > .15 && !this.air ? 1 : 0, 10, dt)
    this.phase += step * 5.2 + (this.air ? dt * 14 : 0)
    const s = Math.sin(this.phase), c = Math.cos(this.phase), g = this.gait
    this.feet.forEach((f, i) => { const k = i ? -1 : 1; f.position.y = .11 + Math.max(0, s * k) * .2 * g; f.position.z = f.userData.z + c * k * .2 * g })
    this.body.position.y = Math.abs(s) * .07 * g
    this.body.rotation.z = s * .08 * g
    this.arms.forEach((a, i) => { a.rotation.x = -s * (i ? -1 : 1) * .7 * g - this.reach * (1.2 + Math.sin(time * 14 + i * 3) * .5); a.rotation.z = a.userData.side * (mood === 'happy' ? .5 + Math.sin(time * 16) * .3 : this.air ? .6 : 0) })
    if (!this.free) {
      const turn = step / Math.max(dt, .001) > .3 && !this.air ? clamp(Math.atan2(dx, Math.max(dz, 0) + .004), -1.05, 1.05) : this.yaw
      this.root.rotation.y = damp(this.root.rotation.y, turn, 9, dt)
    }
    // eyes
    this.blink -= dt
    if (this.blink < -.13) this.blink = 2 + Math.random() * 4
    const open = sleepy ? 0 : this.lids ?? (mood === 'guard' ? .5 : 1)
    this.lid = damp(this.lid, this.blink < 0 ? 1.4 : open >= .5 ? lerp(.12, -1.1, (open - .5) * 2) : lerp(1.42, .12, open * 2), this.blink < 0 ? 40 : 11, dt)
    const local = this.body.worldToLocal(_v.copy(this.look))
    for (const e of this.eyes) {
      e.lid.rotation.x = this.lid
      e.ball.rotation.y = damp(e.ball.rotation.y, clamp(Math.atan2(local.x - e.position.x, Math.max(local.z, .5)), -.6, .6), 12, dt)
      e.ball.rotation.x = damp(e.ball.rotation.x, clamp(-Math.atan2(local.y - e.position.y, Math.hypot(local.x, Math.max(local.z, .5))), -.5, .5), 12, dt)
    }
    // mouth
    this.chew = Math.max(0, this.chew - dt)
    const m = this.mouth, chewing = this.chew > 0
    const which = chewing ? (Math.sin(this.chew * 22) > 0 ? 'open' : 'flat') : { calm: 'smile', guard: 'flat', sleep: 'oh', happy: 'open', hungry: 'open' }[mood]
    for (const k of ['smile', 'flat', 'oh', 'open']) m[k].visible = k === which
    m.scale.setScalar(damp(m.scale.x, mood === 'hungry' && !chewing ? 1.35 : 1, 10, dt))
    return scale
  }
}
const _v = new T.Vector3()

// Apps, as the snacks they are.
const APPS = {
  play: [0xd9362b, () => { const s = new T.Shape(); s.moveTo(-.13, .19); s.lineTo(.2, 0); s.lineTo(-.13, -.19); s.closePath(); return s }],
  heart: [0xd23f86, () => { const s = new T.Shape(); s.moveTo(0, -.2); s.bezierCurveTo(-.36, .04, -.2, .27, 0, .1); s.bezierCurveTo(.2, .27, .36, .04, 0, -.2); return s }],
  chat: [0x2f7fd1, () => { const s = new T.Shape(); s.moveTo(-.2, .16); s.lineTo(.2, .16); s.lineTo(.2, -.08); s.lineTo(-.02, -.08); s.lineTo(-.14, -.21); s.lineTo(-.14, -.08); s.lineTo(-.2, -.08); s.closePath(); return s }],
  bolt: [0xf0a02e, () => { const s = new T.Shape(); s.moveTo(.05, .24); s.lineTo(-.16, -.04); s.lineTo(0, -.04); s.lineTo(-.05, -.24); s.lineTo(.16, .05); s.lineTo(.01, .05); s.closePath(); return s }],
}
export const appKinds = Object.keys(APPS)
export function appTile(kind) {
  const [color, shape] = APPS[kind], g = new T.Group()
  g.add(mesh(new T.RoundedBoxGeometry(.72, .72, .26, 5, .12), clay(color, { roughness: .4 })))
  g.add(mesh(new T.ExtrudeGeometry(shape(), { depth: .04, bevelSize: .02, bevelThickness: .02, bevelSegments: 2 }), white, 0, 0, .12, false))
  return g
}
