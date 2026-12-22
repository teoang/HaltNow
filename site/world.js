// One 3D world behind and in front of the page. Each section of the page has a place in it, GAP apart,
// and the camera moves from one to the next with the scroll.
import * as T from './vendor/three.js'
import { Monster, appTile, appKinds, clay, mesh } from './monsters.js'

const { lerp, clamp, damp, smoothstep } = T.MathUtils
const GAP = 40
const v3 = (x, y, z) => new T.Vector3(x, y, z)

export function createWorld(canvas, { dark, sound, on }) {
  const renderer = new T.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'low-power' })
  renderer.outputColorSpace = T.SRGBColorSpace
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = T.PCFShadowMap
  renderer.autoClear = false
  const scene = new T.Scene(), camera = new T.PerspectiveCamera(30, 1, .1, 120)
  const sky = new T.HemisphereLight(0xffffff, 0x9fbf98, 1.9), sun = new T.DirectionalLight(0xfff4e0, 2.3)
  sun.castShadow = true
  sun.shadow.mapSize.set(1024, 1024); sun.shadow.radius = 5; sun.shadow.bias = -.0006; sun.shadow.normalBias = .03
  Object.assign(sun.shadow.camera, { left: -8, right: 8, top: 8, bottom: -5, near: 1, far: 40 })
  const floor = mesh(new T.PlaneGeometry(400, 60).rotateX(-Math.PI / 2), new T.ShadowMaterial({ opacity: dark ? .4 : .2 }))
  floor.castShadow = false
  scene.add(sky, sun, sun.target, floor)

  const actors = [], pickable = []
  const cast = (kind, place, x = 0, y = 0, z = 0, scale = 1) => {
    const m = new Monster(kind)
    m.pos.set(x, y, z); m.root.scale.setScalar(scale)
    place.add(m.root); actors.push(m); pickable.push(m.root); m.place = place
    return m
  }
  const places = Array.from({ length: 6 }, (_, i) => { const g = new T.Group(); g.position.x = i * GAP; scene.add(g); return g })
  const stand = (r, color, h = .3, n = 14) => { // the wavy cookie of the app, as a table
    const s = new T.Shape()
    for (let i = 0; i <= 200; i++) { const a = i / 200 * Math.PI * 2, k = r * (1 + .035 * Math.cos(a * n)); s[i ? 'lineTo' : 'moveTo'](k * Math.cos(a), k * Math.sin(a)) }
    const m = mesh(new T.ExtrudeGeometry(s, { depth: h, bevelSize: .06, bevelThickness: .06, bevelSegments: 3 }).rotateX(-Math.PI / 2), clay(color))
    m.position.y = -h - .06
    return m
  }
  let quiet = false, pointer = v3(0, 1, 30), width = 1, height = 1, phone = false, moved = 0, time = 0

  // ---- 0 and end: the four, hungry
  const home = places[0]
  home.add(stand(3.4, dark ? 0x4a8a4b : 0x86bd80))
  const four = [cast('fuzz', home, -2, 0, .8), cast('blob', home, -.55, 0, -.75, 1.25), cast('mochi', home, .35, 0, 1.65), cast('hal', home, 1.75, 0, -.2, 1.12)]
  const snacks = []
  let nextSnack = 1.5
  function drop(x, low) { // low: from just above their heads, not across the words
    if (snacks.length > 5) return
    const kind = appKinds[Math.floor(Math.random() * 4)], tile = appTile(kind)
    const eater = four.reduce((a, b) => Math.abs(b.pos.x - x) < Math.abs(a.pos.x - x) ? b : a)
    tile.position.set(clamp(x, eater.pos.x - .25, eater.pos.x + .25), low ? 3.3 : 7.2, eater.pos.z + .55); if (low) tile.scale.setScalar(.02)
    home.add(tile)
    snacks.push({ tile, eater, v: low ? -1.5 : 0, spin: Math.random() * 2 - 1 })
  }
  const homeUpdate = (p, dt) => {
    nextSnack -= dt
    if (nextSnack < 0 && !quiet) { nextSnack = p > 1 ? .7 : 2.6 + Math.random() * 1.5; drop(Math.random() * 4.6 - 2.1, p > 1 || phone) }
    for (const s of [...snacks]) {
      const { tile, eater } = s, top = eater.pos.y + eater.height * eater.root.scale.x
      s.v += 5.5 * dt
      tile.position.y -= s.v * dt; tile.rotation.z += s.spin * dt; tile.rotation.y += dt * 1.4
      eater.watch = tile
      eater.mood = 'hungry'; eater.reach = damp(eater.reach, 1, 8, dt)
      if (tile.position.y < top + 1.5 && !eater.air && !s.jumped) { s.jumped = true; eater.hop(.85, null, .5) }
      if (tile.scale.x < 1) tile.scale.setScalar(Math.min(1, tile.scale.x + dt * 5))
      if (tile.position.y < top + .15) tile.scale.setScalar(Math.max(.01, tile.scale.x - dt * 7))
      if (tile.position.y < top - .55 || tile.position.y < top + .15 && tile.scale.x < .05) {
        home.remove(tile); snacks.splice(snacks.indexOf(s), 1)
        eater.eat(); eater.mood = 'calm'; eater.watch = null; sound('munch')
      }
    }
    four.forEach((m, i) => {
      if (!m.watch) m.reach = damp(m.reach, 0, 6, dt)
      if (p > 1 && !m.air && Math.random() < dt * .5) m.hop(.5 + Math.random() * .5, null, .5)
      m.yaw = clamp((pointer.x - m.pos.x) * .06, -.45, .45)
    })
  }

  // ---- 1: the urge is a sea that calms down
  const seaPlace = places[1], SW = 30, SD = 15
  const seaGeo = new T.PlaneGeometry(SW, SD, 150, 64).rotateX(-Math.PI / 2)
  const sea = mesh(seaGeo, clay(dark ? 0x35683a : 0x5f9a5c, { roughness: .42 }))
  sea.position.z = 2.4
  seaPlace.add(sea)
  const surfer = cast('fuzz', seaPlace, -3, 0, 1.2), bait = appTile('play')
  seaPlace.add(bait)
  const flock = Array.from({ length: 5 }, (_, i) => { const t = appTile(appKinds[i % 4]); t.position.set(-6 + i * 3.1, 0, -2.4 - (i % 2) * 1.2); seaPlace.add(t); return t })
  let swell = 1, drift = 0
  const wave = (x, z) => swell * (.75 * Math.sin(x * 1.15 - drift * 2.1) * Math.cos(z * .55 + drift * .6) + .32 * Math.sin(x * 2.3 + z * 1.4 + drift * 2.7))
  const seaUpdate = (p, dt) => {
    swell = damp(swell, Math.pow(1 - clamp(p * 1.12, 0, 1), 1.25) * 1.05, 6, dt); drift += dt * (.5 + swell * .9)
    const a = seaGeo.attributes.position
    for (let i = 0; i < a.count; i++) a.setY(i, wave(a.getX(i), a.getZ(i) + 2.4))
    a.needsUpdate = true; seaGeo.computeVertexNormals()
    const span = phone ? 1.5 : 2.6, tx = lerp(-span, span * .72, clamp(p, 0, 1))
    surfer.walk(tx, 1.2, dt, 3.2)
    const y = wave(surfer.pos.x, 1.2)
    if (!surfer.air) surfer.pos.y = y
    surfer.root.rotation.z = -Math.atan2(wave(surfer.pos.x - .3, 1.2) - wave(surfer.pos.x + .3, 1.2), .6) * .7
    surfer.lids = p < .45 ? null : clamp(1.35 - p * 1.5, .02, 1); surfer.mood = p < .4 ? 'hungry' : p < .82 ? 'guard' : p < .9 ? 'sleep' : 'calm'
    if (p > .9) surfer.lids = null
    surfer.reach = damp(surfer.reach, p < .4 ? 1 : 0, 5, dt); surfer.yaw = p < .8 ? .55 : 0
    const away = smoothstep(p, .5, .85)
    bait.position.set(surfer.pos.x + 1.55 + away * 4.5, y + 1.7 + Math.sin(time * 3) * .2 - away * 1.3, 1.4)
    bait.rotation.set(0, Math.sin(time * 2) * .5, Math.sin(time * 2.6) * .2); bait.scale.setScalar(Math.max(.01, 1 - smoothstep(p, .7, .85)))
    surfer.watch = p < .7 ? bait : null
    flock.forEach((t, i) => { t.position.y = wave(t.position.x, t.position.z) + .2 + Math.abs(Math.sin(time * 2.2 + i * 1.7)) * 1.7 * swell - (1 - swell) * 1.1; t.rotation.z = Math.sin(time * 1.6 + i) * .5 * swell; t.visible = swell > .06 })
    floor.visible = false
  }

  // ---- 2: the glass, down at once, up after the delay
  const gatePlace = places[2]
  gatePlace.add(stand(2.5, dark ? 0x8a5a20 : 0xf0a95e))
  const lunch = appKinds.slice(0, 3).map((k, i) => { const t = appTile(k); t.position.set((i - 1) * .92, .42, i === 1 ? .35 : 0); t.rotation.y = (1 - i) * .3; gatePlace.add(t); return Object.assign(t, { home: t.position.clone() }) })
  const glass = new T.Group(), R = 1.75
  const pane = new T.MeshStandardMaterial({ color: dark ? 0xffe9cc : 0xffffff, transparent: true, opacity: .24, roughness: .08, side: T.DoubleSide, depthWrite: false })
  const bell = mesh(new T.LatheGeometry([...Array(25)].map((_, i) => { const a = i / 24 * Math.PI / 2; return new T.Vector2(R * Math.cos(a) + .0001, .75 + R * .92 * Math.sin(a)) }).reverse().concat([new T.Vector2(R, 0)]), 64), pane, 0, 0, 0, false)
  bell.castShadow = false
  glass.add(bell, mesh(new T.TorusGeometry(R, .09, 14, 72).rotateX(Math.PI / 2), clay(dark ? 0xffbf78 : 0x6e3900), 0, .06, 0), mesh(new T.SphereGeometry(.2, 24, 16), clay(dark ? 0xffbf78 : 0x6e3900), 0, .75 + R * .92 + .14, 0))
  const shine = mesh(new T.TorusGeometry(R * .86, .05, 8, 30, .7).rotateZ(2.05), new T.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: .7 }), 0, .75, .55, false)
  glass.add(shine); gatePlace.add(glass)
  // the hourglass
  const timer = new T.Group(), half = [[0, .04], [.09, .06], [.44, .5], [.46, .84]].map(([x, y]) => new T.Vector2(x, y)), wood = clay(dark ? 0xffbf78 : 0x6e3900)
  for (const s of [1, -1]) {
    const g = mesh(new T.LatheGeometry(half, 40), pane.clone(), 0, 0, 0, false); g.scale.y = s
    timer.add(g, mesh(new T.CylinderGeometry(.58, .58, .12, 40), wood, 0, s * .9, 0))
    for (const x of [-.5, .5]) if (s > 0) timer.add(mesh(new T.CylinderGeometry(.035, .035, 1.8, 10), wood, x, 0, 0))
  }
  const sandMat = clay(dark ? 0xffa53d : 0xe87a12), sandTop = mesh(new T.ConeGeometry(.42, .78, 36).rotateX(Math.PI).translate(0, .39, 0), sandMat, 0, .04, 0, false)
  const sandLow = mesh(new T.ConeGeometry(.43, .5, 36).translate(0, .25, 0), sandMat, 0, -.84, 0, false), stream = mesh(new T.CylinderGeometry(.018, .018, .8, 8), sandMat, 0, -.4, 0, false)
  timer.add(sandTop, sandLow, stream); timer.traverse(o => { o.castShadow = false }); gatePlace.add(timer)
  const guardian = cast('blob', gatePlace, 2.75, 0, .5), thief = cast('fuzz', gatePlace, -2.2, 0, 1.2, .92)
  const gate = { state: 'closed', left: 0, total: 10, y: 0, v: 0, turn: 0, climb: 0, act: 'plot', clock: 1.5, side: -1 }
  function dropGlass() { gate.falling = true; gate.v = 0 }
  const gateApi = {
    unblock() { if (gate.state !== 'closed') return; gate.state = 'waiting'; gate.left = gate.total; gate.turn = Math.PI; guardian.mood = 'guard'; sound('flip') },
    cancel() { if (gate.state !== 'waiting') return; gate.state = 'closed'; guardian.mood = 'calm'; guardian.poke(); sound('good') },
    block() {
      if (gate.state !== 'open') return
      gate.state = 'closed'; dropGlass(); guardian.mood = 'calm'
      if (Math.hypot(thief.pos.x, thief.pos.z) < 2) thief.hop(1.6, v3(-2.6, 0, 1.3), .6)
      gate.act = 'plot'; gate.clock = 2
    },
  }
  const onBell = a => { const r = R + .12; return a < .75 ? v3(-r, a, .35) : (() => { const q = (a - .75) / (R * .92); return v3(-r * Math.cos(q), .75 + r * .92 * Math.sin(q), .35) })() }
  const gateUpdate = (p, dt) => {
    if (gate.state === 'waiting') {
      gate.left -= dt
      on.wait?.(clamp(gate.left / gate.total, 0, 1))
      if (gate.left <= 0) { gate.state = 'open'; guardian.mood = 'calm'; sound('open'); on.open?.(); gate.act = 'feast'; gate.clock = .9 }
    }
    const f = gate.state === 'waiting' ? clamp(gate.left / gate.total, 0, 1) : gate.state === 'open' ? 0 : 1
    if (gate.state === 'open') gate.y = damp(gate.y, 4.4, 2.6, dt)
    else if (gate.y > 0 || gate.falling) {
      gate.v -= 26 * dt; gate.y += gate.v * dt
      if (gate.y <= 0) { gate.y = 0; if (gate.v < -3) { gate.v *= -.24; sound('thud'); lunch.forEach(t => t.kick = 1); guardian.bump(); thief.bump() } else gate.v = 0; gate.falling = gate.v > 0 }
    }
    glass.position.y = gate.y
    glass.rotation.z = gate.act === 'climb' || gate.act === 'nibble' ? Math.sin(time * 9) * .012 : 0
    // sand
    gate.turn = damp(gate.turn, 0, 6, dt); timer.rotation.z = gate.turn
    const t = Math.cbrt(f); sandTop.scale.set(t, t, t).multiplyScalar(1).addScalar(.001); sandLow.scale.set(1 - f * .55, Math.max(.02, 1 - f), 1 - f * .55)
    stream.visible = gate.state === 'waiting' && Math.abs(gate.turn) < .3
    timer.position.set(phone ? 2.1 : 3.2, 1 + (phone ? 2.25 : 2.35) + Math.sin(time * 1.5) * .08, -.6)
    guardian.pos.x = phone ? 2.3 : 2.75
    guardian.watch = gate.act === 'climb' || gate.act === 'nibble' ? thief.root : null
    // the apps play when free, sit still under glass
    lunch.forEach((a, i) => {
      a.kick = damp(a.kick ?? 0, 0, 5, dt)
      const free = gate.state === 'open' ? 1 : 0
      a.position.y = a.home.y + (free ? Math.abs(Math.sin(time * 5 + i * 1.3)) * .55 : 0) + a.kick * .25
      a.rotation.z = free ? Math.sin(time * 5 + i) * .25 : a.kick * .2
      a.scale.setScalar(damp(a.scale.x, a.eaten && gate.state === 'open' ? .001 : 1, 9, dt)); if (gate.state === 'closed') a.eaten = false
    })
    // Fuzz is the urge: climbs, slides, nibbles; gets sleepy while the sand runs
    gate.clock -= dt
    thief.lids = gate.state === 'waiting' && gate.act === 'sit' ? clamp(f * 1.15, 0, 1) : null
    if (thief.air) { thief.free = false; return }
    const ground = v3(-2.55, 0, 1.3)
    if (gate.state === 'waiting' && gate.act !== 'sit' && gate.act !== 'climb' && gate.act !== 'slide') { gate.act = 'sit' }
    switch (gate.act) {
      case 'plot':
        thief.mood = 'hungry'; thief.reach = damp(thief.reach, 1, 5, dt); thief.watch = lunch[1]; thief.yaw = .7
        if (thief.walk(ground.x, ground.z, dt) && gate.clock < 0) { gate.act = 'climb'; gate.climb = 0; thief.hop(.4, onBell(0), .35) }
        break
      case 'climb': {
        gate.climb += dt * .85
        const a = onBell(gate.climb), q = gate.climb < .75 ? 0 : (gate.climb - .75) / (R * .92)
        thief.free = true; thief.mood = 'hungry'; thief.reach = 1; thief.pos.copy(a); thief.root.rotation.set(0, .5, Math.PI / 2 - q)
        if (gate.climb > .75 + R * .92 * 1.32) { gate.act = 'nibble'; gate.clock = 2.2; thief.eat(); sound('munch') }
        break
      }
      case 'nibble':
        thief.free = true; thief.watch = lunch[1]; thief.mood = 'hungry'
        if (thief.chew <= 0) thief.chew = .8
        if (gate.clock < 0) { gate.act = 'slide'; sound('slide') }
        break
      case 'slide': {
        gate.climb -= dt * 3.4
        thief.free = true; thief.mood = 'guard'; thief.reach = 0
        const q = Math.max(0, (gate.climb - .75) / (R * .92))
        thief.pos.copy(onBell(Math.max(gate.climb, 0))); thief.root.rotation.set(0, .3, Math.PI / 2 - q)
        if (gate.climb <= 0) { thief.free = false; thief.root.rotation.set(0, 0, 0); thief.hop(.5, ground, .4); gate.act = gate.state === 'waiting' ? 'sit' : 'plot'; gate.clock = 3 }
        break
      }
      case 'sit':
        thief.free = false; thief.root.rotation.z = damp(thief.root.rotation.z, 0, 8, dt); thief.reach = damp(thief.reach, 0, 5, dt); thief.mood = f > .6 ? 'calm' : f > .3 ? 'guard' : 'sleep'; thief.watch = timer; thief.yaw = .5
        thief.walk(-2.1, 1.75, dt)
        if (gate.state === 'closed') { gate.act = 'plot'; gate.clock = 3.5 }
        break
      case 'feast': {
        thief.mood = 'hungry'; thief.reach = 1; thief.lids = null
        if (gate.clock > 0) break
        const a = lunch.find(a => !a.eaten)
        if (!a) { thief.mood = 'happy'; thief.reach = 0; break }
        thief.hop(.9, v3(a.home.x, 0, a.home.z + .75), .5, () => { if (gate.state !== 'open') return; a.eaten = true; thief.eat(); sound('munch') })
        gate.clock = 1.7
      }
    }
  }

  // ---- 3: a day, with its places
  const dayPlace = places[3]
  dayPlace.add(stand(3.3, dark ? 0x1f5a63 : 0x7ccbd6))
  const house = new T.Group(), wall = clay(0xfff4df), roof = clay(0xd9693a), dim = clay(0x5b4a3a)
  house.add(mesh(new T.RoundedBoxGeometry(1.5, 1.2, 1.2, 4, .1), wall, 0, .6, 0), mesh(new T.ConeGeometry(1.32, .85, 4).rotateY(Math.PI / 4), roof, 0, 1.6, 0), mesh(new T.RoundedBoxGeometry(.4, .72, .1, 4, .05), dim, .3, .38, .6))
  const lamp = clay(0x9fd6e0, { emissive: 0xffc861, emissiveIntensity: 0 }); house.add(mesh(new T.RoundedBoxGeometry(.42, .42, .1, 4, .05), lamp, -.35, .72, .6)); house.position.set(-1.75, 0, -.9); house.rotation.y = .3
  const gym = new T.Group(), iron = clay(0x33434a, { roughness: .35 })
  gym.add(mesh(new T.CylinderGeometry(.07, .07, 1.9, 14).rotateZ(Math.PI / 2), iron, 0, 0, 0))
  for (const s of [-1, 1]) gym.add(mesh(new T.CylinderGeometry(.5, .5, .2, 36).rotateZ(Math.PI / 2), roof, s * .68, 0, 0), mesh(new T.CylinderGeometry(.35, .35, .16, 36).rotateZ(Math.PI / 2), iron, s * .87, 0, 0))
  gym.position.set(1.95, .55, -.7); gym.rotation.y = -.35
  const tree = new T.Group(); tree.add(mesh(new T.CylinderGeometry(.09, .12, .7, 12), dim, 0, .35, 0), mesh(new T.SphereGeometry(.55, 24, 18), clay(0x5f9a5c), 0, 1.05, 0), mesh(new T.SphereGeometry(.38, 24, 18), clay(0x7dbd75), .32, .85, .15)); tree.position.set(.15, 0, -1.6)
  const orb = mesh(new T.SphereGeometry(.42, 28, 20), clay(0xffd35c, { emissive: 0xffb52e, emissiveIntensity: .7 }), 0, 0, 0, false), moon = mesh(new T.SphereGeometry(.34, 28, 20), clay(0xf3f5e6, { emissive: 0xd9e4ff, emissiveIntensity: .55 }), 0, 0, 0, false)
  dayPlace.add(house, gym, tree, orb, moon)
  const walker = cast('mochi', dayPlace, -1.4, 0, .9, .82), day = { hour: 6, auto: true, night: 1 }, tempt = appTile('heart')
  dayPlace.add(tempt)
  const dayUpdate = (p, dt) => {
    if (day.auto && !quiet) day.hour = (day.hour + dt * 1.15) % 24
    const h = day.hour, at = h < 8 || h >= 20 ? 'home' : h >= 18 ? 'gym' : 'out', asleep = h >= 22 || h < 6.5
    day.night = damp(day.night, h < 6 || h > 20.5 ? 1 : h < 7.5 ? 1 - (h - 6) / 1.5 : h > 19 ? (h - 19) / 1.5 : 0, 7, dt)
    const a = (h - 6) / 24 * Math.PI * 2, rx = phone ? 2.6 : 3.5
    orb.position.set(-Math.cos(a) * rx, Math.sin(a) * 4 + .8, -2.4); moon.position.set(Math.cos(a) * rx, -Math.sin(a) * 4 + .8, -2.4)
    orb.visible = orb.position.y > -.4; moon.visible = moon.position.y > -.4
    lamp.emissiveIntensity = at === 'home' && !asleep && day.night > .3 ? 1.3 : 0
    const spot = { home: [-1.15, .75], gym: [1.75, .65], out: [.3, .9] }[at]
    const there = walker.walk(spot[0], spot[1], dt, 2.6)
    if (at === 'gym' && there && !walker.air && !quiet) walker.hop(.55, null, .5)
    walker.mood = asleep && there ? 'sleep' : at === 'gym' ? 'happy' : 'hungry'
    if (at === 'out') walker.mood = 'calm'
    gym.position.y = .55 + (at === 'gym' && there ? Math.abs(Math.sin(time * 5)) * .25 : 0)
    // the app it would love to have hovers out of reach, and goes grey where a profile blocks it
    tempt.position.set(walker.pos.x + .1, 2.15 + Math.sin(time * 2.4) * .12, walker.pos.z + .3); tempt.rotation.y = Math.sin(time * 1.3) * .5
    const free = at === 'out'; tempt.scale.setScalar(damp(tempt.scale.x, free ? .8 : .001, 8, dt)); walker.watch = free ? tempt : null; walker.reach = damp(walker.reach, free ? 1 : 0, 6, dt)
    on.hour?.(h, { home: at === 'home', gym: at === 'gym', sleep: asleep })
  }

  // ---- 4: Hal at the door
  const halPlace = places[4], hal = cast('hal', halPlace, .35, 0, -1.3, 1.75), runner = cast('fuzz', halPlace, -2.5, 0, 1.1, .85)
  halPlace.add(stand(3.6, dark ? 0x1f4a25 : 0x1f4a25))
  const jamb = clay(0x7fae78), door = new T.Group(), hinge = new T.Group()
  door.add(mesh(new T.RoundedBoxGeometry(.18, 2.3, .3, 4, .06), jamb, -.75, 1.15, 0), mesh(new T.RoundedBoxGeometry(.18, 2.3, .3, 4, .06), jamb, .75, 1.15, 0), mesh(new T.RoundedBoxGeometry(1.68, .18, .3, 4, .06), jamb, 0, 2.3, 0))
  const beyond = mesh(new T.PlaneGeometry(1.35, 2.2), new T.MeshBasicMaterial({ color: 0xffe9a8 }), 0, 1.15, -.1, false)
  hinge.add(mesh(new T.RoundedBoxGeometry(1.34, 2.16, .12, 4, .05), clay(0xd9693a), .67, 0, 0), mesh(new T.SphereGeometry(.09, 16, 12), clay(0xffd35c), 1.16, 0, .12)); hinge.position.set(-.67, 1.13, .02)
  door.add(beyond, hinge); door.position.set(2.75, 0, -.35); door.rotation.y = -.45; halPlace.add(door)
  const cord = mesh(new T.TubeGeometry(new T.CatmullRomCurve3([v3(-.9, .35, -1.3), v3(-1.5, .05, -.6), v3(-2.1, .05, -.7), v3(-2.7, .05, -.1), v3(-3.1, .05, -.5)]), 40, .06, 10), clay(0xffbf78)); halPlace.add(cord)
  const trap = { open: .75, trick: null, step: 0, t: 0 }
  function trick(name) { if (trap.trick) return false; Object.assign(trap, { trick: name, step: 0, t: 0 }); runner.mood = 'hungry'; return true }
  const back = v3(-2.5, 0, 1.1)
  const caught = () => { hal.mood = 'guard'; hal.bump(-3); trap.step = 9; trap.t = 0; sound('no'); on.caught?.(trap.trick) }
  const halUpdate = (p, dt) => {
    trap.t += dt
    let lean = 0, wantDoor = .95
    hal.watch = trap.trick ? runner.root : null
    if (!trap.trick) { runner.walk(back.x, back.z, dt); runner.mood = 'calm'; runner.reach = damp(runner.reach, 0, 5, dt); runner.watch = beyond; runner.yaw = .7; hal.mood = 'calm' }
    else if (trap.step === 9) { // caught
      lean = trap.trick === 'uninstall' ? -.2 : 0; wantDoor = trap.trick === 'uninstall' ? 0 : .95
      if (trap.t > .25 && !trap.sent) { trap.sent = true; runner.free = false; runner.root.rotation.set(0, 0, 0); runner.mood = 'guard'; runner.hop(2.1, back, .75) }
      if (trap.t > 1.5) { trap.trick = null; trap.sent = false }
    } else if (trap.trick === 'uninstall') {
      runner.reach = 1
      if (runner.walk(2.15, .75, dt, 5)) caught(); else if (runner.pos.x > .9) wantDoor = .1
    } else if (trap.trick === 'stop') { // up Hal, to cover the lens
      const wallX = .35 - 1.42, topY = 3.15
      if (trap.step === 0) { if (runner.walk(wallX - .2, -.9, dt, 5)) { trap.step = 1; trap.t = 0 } }
      else if (trap.step === 1) { runner.free = true; runner.reach = 1; runner.pos.set(wallX, Math.min(.2 + trap.t * 2.6, 2.6), -.9); runner.root.rotation.set(0, .4, Math.PI / 2); if (runner.pos.y >= 2.6) { trap.step = 2; trap.t = 0; runner.free = false; runner.root.rotation.set(0, 0, 0); runner.hop(.6, v3(.35, topY, -1.1), .45) } }
      else { runner.mood = 'happy'; if (trap.t > 1.3) { hal.hop(.7, null, .4); caught() } }
    } else { // chews the cable
      if (trap.step === 0) { runner.reach = 1; if (runner.walk(-2.15, .1, dt, 5)) { trap.step = 1; trap.t = 0; runner.watch = null } }
      else { if (runner.chew <= 0) { runner.eat(); sound('munch') } if (trap.t > 1.5) caught() }
    }
    trap.open = damp(trap.open, wantDoor, wantDoor < .2 ? 16 : 3, dt); hinge.rotation.y = -trap.open * 1.7
    hal.body.rotation.z += 0; hal.root.rotation.z = damp(hal.root.rotation.z, lean, 9, dt)
    hal.yaw = clamp((runner.pos.x - hal.pos.x) * .09, -.35, .35)
  }

  // ---- 5: Mochi sleeps, and Blob climbs on top
  const nap = places[5], sleeper = cast('mochi', nap, 0, 0, 0, 1.75), guest = cast('blob', nap, -3, 0, .6, .78)
  nap.add(stand(2.9, dark ? 0x3b5038 : 0x9fcf97)); sleeper.mood = 'sleep'
  const zed = () => { const g = new T.Group(), m = clay(dark ? 0xd9fbd2 : 0x38663a); g.add(mesh(new T.RoundedBoxGeometry(.4, .1, .1, 3, .04), m, 0, .2, 0, false), mesh(new T.RoundedBoxGeometry(.4, .1, .1, 3, .04), m, 0, -.2, 0, false)); const d = mesh(new T.RoundedBoxGeometry(.5, .1, .1, 3, .04), m, 0, 0, 0, false); d.rotation.z = .8; g.add(d); nap.add(g); return g }
  const zeds = [zed(), zed(), zed()], doze = { act: 'walk', t: 0 }
  const napUpdate = (p, dt) => {
    zeds.forEach((z, i) => { const k = (time * .22 + i / 3) % 1; z.position.set(1.1 + k * 1.3 + Math.sin(k * 9) * .15, 2.4 + k * 2.3, .3); z.scale.setScalar(Math.sin(k * Math.PI) * (.6 + k * .7) + .001); z.rotation.z = Math.sin(time + i) * .2 })
    doze.t += dt
    if (doze.act === 'walk') { guest.mood = 'calm'; if (guest.walk(-2.15, .5, dt, 1)) { doze.act = 'climb'; doze.t = 0 } }
    else if (doze.act === 'climb') { guest.free = true; const k = Math.min(doze.t / 2.2, 1); guest.pos.set(-2 + k * .55, .3 + k * 1.35, .4); guest.root.rotation.set(0, .3, 1.1 - k * .75); if (k === 1) { guest.free = false; guest.root.rotation.set(0, 0, 0); guest.hop(.5, v3(0, 2.02, .25), .5, () => sleeper.bump(-4)); doze.act = 'rest'; doze.t = 0 } }
    else if (!guest.air) { guest.mood = doze.t > 2.5 ? 'sleep' : 'calm'; guest.pos.y = 2.02 + sleeper.squash * 2 + Math.sin(time * 1.6 + sleeper.phase * .1) * .06 }
    if (sleeper.glad > 0 && doze.act === 'rest' && !guest.air) { doze.act = 'off'; guest.hop(1.4, v3(-2.9, 0, .8), .8, () => { doze.act = 'walk' }) }
  }

  const updates = [homeUpdate, seaUpdate, gateUpdate, dayUpdate, halUpdate, napUpdate]
  // camera: distance, height, where it looks, and where the scene sits on a wide and on a tall screen
  const VIEW = [
    { d: 15.5, y: 3.5, at: 1.35, wide: [.235, .05], tall: [0, .24], w: 7.6 },
    { d: 15, y: 4, at: 1, wide: [.17, .15], tall: [0, .2], w: 6.6 },
    { d: 15.5, y: 3.9, at: 1.8, wide: [.215, .02], tall: [0, .13], w: 7.6 },
    { d: 16, y: 4.6, at: 1.75, wide: [.215, .03], tall: [0, .1], w: 7.9 },
    { d: 15.5, y: 3.2, at: 1.6, wide: [.215, .04], tall: [0, .2], w: 7.9 },
    { d: 13.5, y: 3.2, at: 1.9, wide: [.22, .02], tall: [0, .2], w: 6.4 },
    { d: 15.5, y: 3.2, at: 1.3, wide: [0, .22], tall: [0, .24], w: 7.6 },
  ]
  const TALL = [4.4, 0, 5.3, 5, 4.7, 4.9, 4.4], slots = [] // how tall each scene is, and the free band it gets on a phone
  // ---- climbers: monsters that walk on the page itself, measured in pixels
  const paper = new T.Scene(), ortho = new T.OrthographicCamera(0, 1, 0, -1, -400, 400)
  paper.add(new T.HemisphereLight(0xffffff, 0x9fbf98, 2.1)); { const l = new T.DirectionalLight(0xfff4e0, 2); l.position.set(-1, 2, 3); paper.add(l) }
  const climbers = []
  function climber(kind, list) {
    const m = new Monster(kind); paper.add(m.root); pickable.push(m.root); m.root.visible = false
    climbers.push({ m, list, i: 0, act: 'in', u: 0, t: 0 })
  }
  const topOf = (r, u, s) => v3(r.left + u * r.width, -r.top + s * .02, 0)
  function climbUpdate(c, dt) {
    const s = phone ? 25 : 36, m = c.m, el = c.list[c.i], r = el.getBoundingClientRect(), seen = r.top > 90 && r.top < height - 40
    m.root.scale.setScalar(s); c.t += dt
    const mine = c.list.some(e => { const q = e.getBoundingClientRect(); return q.bottom > -80 && q.top < height + 80 })
    m.root.visible = mine
    if (!mine) { c.act = 'in'; return }
    const wall = r.left > s * 2.2 && r.height > 120
    if (c.act === 'in') { c.u = wall ? 0 : .12; c.act = wall ? 'wall' : 'top'; c.t = 0; c.h = Math.min(r.height * .75, 330) }
    if (c.act === 'wall') {
      c.h -= dt * s * 2.1; m.free = true; m.mood = 'hungry'; m.reach = 1
      m.pos.set(r.left, -r.top - Math.max(c.h, 0), 0); m.root.rotation.set(0, .35, Math.PI / 2)
      if (c.h <= 0) { c.act = 'top'; c.u = Math.min(.12, s / r.width); m.squashV += 4; c.t = 0 }
    } else if (c.act === 'top') {
      m.free = false; m.root.rotation.z = damp(m.root.rotation.z, 0, 10, dt); m.reach = 0; m.mood = 'calm'
      c.goal ??= .3 + Math.random() * .5
      const d = c.goal - c.u; c.u += Math.sign(d) * Math.min(Math.abs(d), dt * s * 2.2 / r.width)
      m.pos.copy(topOf(r, c.u, s))
      if (Math.abs(d) < .004) { c.act = 'bite'; c.t = 0; c.goal = null }
    } else if (c.act === 'bite') {
      m.pos.copy(topOf(r, c.u, s)); m.mood = 'hungry'
      if (c.t > .5 && !c.bit) { c.bit = true; m.eat(); sound('munch'); el.style.setProperty('--bite', c.u * 100 + '%'); el.classList.add('bitten'); setTimeout(() => el.classList.remove('bitten'), 5200) }
      if (c.t > 2.6) {
        c.bit = false; c.act = 'leap'; c.t = 0; c.from = m.pos.clone()
        const near = c.list.map((e, i) => [i, e.getBoundingClientRect()]).filter(([i, q]) => i !== c.i && q.top > 100 && q.top < height - 60)
        if (near.length) c.i = near[Math.floor(Math.random() * near.length)][0]
        c.u = .15 + Math.random() * .7
      }
    } else if (c.act === 'leap') {
      const k = Math.min(c.t / .75, 1), to = topOf(r, c.u, s); m.mood = 'happy'
      m.pos.lerpVectors(c.from, to, k); m.pos.y += 4 * k * (1 - k) * s * 2.4
      if (k === 1) { m.squashV -= 6; c.act = 'top'; c.goal = null; sound('hop') }
    }
    if (m.air) m.air = null
    m.look.set(moved && performance.now() - moved < 2500 ? c.px ?? 0 : m.pos.x + 200 * (Math.sin(time * .7) > 0 ? 1 : -1), c.py ?? m.pos.y, 260)
    m.update(dt, time, quiet)
  }

  // ---- drawing
  const hit = new T.Raycaster(), eyeAt = v3(0, 0, 0)
  function resize() {
    width = innerWidth; height = innerHeight; phone = width < 900
    renderer.setPixelRatio(Math.min(devicePixelRatio, phone ? 1.75 : 2)); renderer.setSize(width, height, false)
    ortho.right = width; ortho.bottom = -height; ortho.updateProjectionMatrix()
  }
  const seat = i => {
    const v = VIEW[i], s = phone && TALL[i] && slots[i]
    if (!s) return v
    return { ...v, d: Math.max(v.d, TALL[i] * height / (Math.max(s.h, 90) * 2 * Math.tan(Math.PI / 12))), at: v.at + .1, tall: [0, (s.top + s.h / 2) / height - .5] }
  }
  const mix = (a, b, k) => { const o = {}; for (const q of ['d', 'y', 'at', 'w']) o[q] = lerp(a[q], b[q], k); o.sh = (phone ? a.tall : a.wide).map((v, i) => lerp(v, (phone ? b.tall : b.wide)[i], k)); return o }
  const night = new T.Color(0x8fa8ff), warm = new T.Color(0xfff4e0)
  let lit = 1
  /** stage: from and to (places), k between them, progress in each, and the band of the screen the 3D sections cover. */
  function frame(dt, stage, draw = true) {
    time += dt
    if (draw) { renderer.setScissorTest(false); renderer.clear() }
    floor.visible = true
    lit = damp(lit, quiet ? .25 : 1, 4, dt)
    if (stage.bottom > 0 && stage.top < height) {
      const { from, to, k } = stage, live = new Set([from % 6, to % 6]), view = mix(seat(from), seat(to), k)
      places.forEach((p, i) => { p.visible = live.has(i) })
      const x = lerp((from % 6) * GAP, (to % 6) * GAP, k)
      const dist = Math.max(view.d, view.w / (2 * Math.tan(Math.PI / 12) * (width / height)) / (phone ? 1 : .52))
      camera.aspect = width / height
      camera.position.set(x + (moved ? clamp(eyeAt.x, -1, 1) * .5 : 0), view.y + (dist - view.d) * .12, dist)
      camera.setViewOffset(width, height, -view.sh[0] * width, -view.sh[1] * height, width, height)
      camera.lookAt(x, view.at, 0); camera.updateMatrixWorld()
      // the pointer, on a plane in front of everyone
      hit.setFromCamera(eyeAt, camera); const o = hit.ray.origin, d = hit.ray.direction, q = (5 - o.z) / d.z
      pointer.set(o.x + d.x * q - x, clamp(o.y + d.y * q, -1, 8), 5)
      for (const i of live) updates[i](i === from % 6 ? stage.a : stage.b, dt)
      const n = live.has(3) ? day.night * (from === 3 ? 1 - k : k) : 0
      sun.intensity = lerp(2.3, .55, n) * lit; sky.intensity = lerp(1.9, .85, n) * lit; sun.color.copy(warm).lerp(night, n)
      sun.position.set(x - 5, 11, 8); sun.target.position.set(x, 0, 0)
      for (const m of actors) if (m.place.visible) {
        if (m.watch) m.watch.getWorldPosition(m.look); else m.look.set(pointer.x + x, moved ? pointer.y : 1.2, 7)
        m.update(dt, time, quiet)
      }
      if (draw) { const top = clamp(stage.top, 0, height), bottom = clamp(stage.bottom, 0, height)
      renderer.setScissorTest(true); renderer.setScissor(0, height - bottom, width, bottom - top); renderer.render(scene, camera); renderer.setScissorTest(false) }
    }
    let any = false
    for (const c of climbers) { climbUpdate(c, dt); any ||= c.m.root.visible }
    if (any && draw) { renderer.clearDepth(); renderer.render(paper, ortho) }
  }
  function point(x, y) { eyeAt.set(x / width * 2 - 1, 1 - y / height * 2, .5); moved = performance.now(); for (const c of climbers) { c.px = x; c.py = -y } }
  /** Pokes the monster under this point; says if there was one. */
  function poke(x, y, place) {
    point(x, y)
    hit.setFromCamera(eyeAt, ortho)
    let h = hit.intersectObjects(climbers.filter(c => c.m.root.visible).map(c => c.m.root))[0]
    if (h) { const m = h.object.userData.monster; m.squashV -= 9; m.glad = 1.4; sound('squeak'); return true }
    if (place == null) return false
    hit.setFromCamera(eyeAt, camera)
    h = hit.intersectObjects(actors.filter(m => m.place === places[place % 6]).map(m => m.root))[0]
    const m = h?.object.userData.monster
    if (m) { if (m.free) { m.squashV -= 9 } else m.poke(); sound('squeak'); return true }
    if (place % 6 === 0) { hit.setFromCamera(eyeAt, camera); const o = hit.ray.origin, d = hit.ray.direction; drop(o.x + d.x * (-o.z / d.z), place === 6 || phone); sound('hop'); return true }
    return false
  }
  resize(); addEventListener('resize', resize)
  return {
    frame, point, poke, climber, trick, gate: gateApi,
    nightness: () => day.night,
    /** On a phone: the band of the screen, in pixels, that this scene can fill. */
    setSlot(i, top, h) { slots[i] = { top, h } },
    setHour(h) { day.auto = false; day.hour = h },
    setQuiet(q) { quiet = q },
    setDelay(seconds) { gate.total = seconds },
  }
}
