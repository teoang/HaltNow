// Ties the page to the 3D world: scroll, buttons, sounds. Without it, or without 3D, the words are all still there.
import { createWorld } from './world.js'

const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)]
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches
const dark = matchMedia('(prefers-color-scheme: dark)')
const root = document.documentElement
const two = n => String(Math.floor(n)).padStart(2, '0')

// ---- sounds, made on the spot; off until asked for
let audio = null, loud = false
function tone(f, to, len, type = 'sine', vol = .16, at = 0) {
  const t = audio.currentTime + at, o = audio.createOscillator(), g = audio.createGain()
  o.type = type; o.frequency.setValueAtTime(f, t); o.frequency.exponentialRampToValueAtTime(to, t + len)
  g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(vol, t + .012); g.gain.exponentialRampToValueAtTime(.0008, t + len)
  o.connect(g).connect(audio.destination); o.start(t); o.stop(t + len + .02)
}
const SOUNDS = {
  squeak: () => tone(420, 980, .16, 'triangle'), hop: () => tone(260, 540, .13), munch: () => [0, .1, .2].forEach(d => tone(170, 85, .07, 'square', .05, d)),
  thud: () => tone(130, 45, .28, 'sine', .32), flip: () => tone(340, 230, .14, 'triangle'), good: () => [523, 659, 784].forEach((f, i) => tone(f, f, .22, 'sine', .11, i * .08)),
  open: () => tone(200, 520, .5, 'sine', .12), no: () => { tone(150, 92, .32, 'sawtooth', .07); tone(110, 70, .4, 'sine', .2, .05) }, slide: () => tone(900, 240, .5, 'sine', .07), tap: () => tone(620, 700, .05, 'sine', .08),
}
const sound = name => { if (loud) SOUNDS[name]?.() }
$('#sound').onclick = e => {
  loud = !loud; audio ??= new AudioContext(); audio.resume()
  e.target.textContent = loud ? 'Sound on' : 'Sound off'; e.target.setAttribute('aria-pressed', loud); sound('good')
}

// ---- the world
let delay = 1800, state = 'closed', asked = false // of the glass
let world = null
const hooks = {}
try { world = createWorld($('#world'), { dark: dark.matches, sound: n => sound(n), on: hooks }) } catch (e) { console.warn('No 3D here', e); $('#world').remove() }
root.classList.toggle('three', !!world); root.classList.toggle('calm', calm)
dark.addEventListener('change', () => location.reload())

const scenes = ['top', 'urge', 'try', 'day', 'hal', 'nap'].map(id => $('#' + id)), end = $('#end')
const PAPER = dark.matches ? ['#1b361c', '#111410', '#2e1a05', '#0f3036', '#0b1f0d', '#1a1f18'] : ['#38663a', '#cde8c5', '#ffe0bd', '#c3eef4', '#0c2a10', '#d9efd2']
const NIGHT = dark.matches ? '#0a1626' : '#1c2f4d'
const rgb = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16))
const blend = (a, b, k) => a.map((v, i) => v + (b[i] - v) * k)
const ease = k => k * k * (3 - 2 * k)

const beats = $$('.beats article'), clock = $('.clock'), links = $$('.bar a[href^="#"]')
let place = 0, shown = -1, section = ''
function read() {
  const H = innerHeight, rects = scenes.map(s => s.getBoundingClientRect()), e = end.getBoundingClientRect(), mid = H / 2
  const along = r => (mid - r.top) / r.height
  const inside = r => Math.min(Math.max(-r.top / Math.max(r.height - H, 1), 0), 1)
  let st
  if (e.top < H) st = { from: 6, to: 6, k: 0, a: 2, b: 0, top: e.top, bottom: e.bottom }
  else {
    let i = rects.findIndex(r => r.bottom > mid); if (i < 0) i = 5
    const reach = H * .42, r = rects[i]
    const next = r.bottom - mid < reach && i < 5, prev = mid - r.top < reach && i > 0
    if (next) st = { from: i, to: i + 1, k: ease((1 - (r.bottom - mid) / reach) / 2) }
    else if (prev) st = { from: i - 1, to: i, k: ease(.5 + (mid - r.top) / reach / 2) }
    else st = { from: i, to: i, k: 0 }
    Object.assign(st, { a: inside(rects[st.from]), b: inside(rects[st.to]), top: rects[0].top, bottom: rects[5].bottom })
  }
  place = st.k > .5 ? st.to : st.from
  const paper = i => { const c = rgb(PAPER[i % 6]); return i === 3 && world ? blend(c, rgb(NIGHT), world.nightness()) : c }
  document.body.style.backgroundColor = `rgb(${blend(paper(st.from), paper(st.to), st.k).map(Math.round)})`
  $('#day').classList.toggle('night', !!world && world.nightness() > .5)
  // the story
  const p = inside(rects[1]), n = Math.min(3, Math.floor(p * 4))
  if (n !== shown) { shown = n; beats.forEach((b, i) => b.classList.toggle('on', i === n)) }
  const m = 22 * 60 + 41 + Math.round(p * 31); clock.textContent = `${Math.floor(m / 60)}:${two(m % 60)}`
  // the bar
  const spots = links.map(a => $(a.hash)), now = spots.reduce((best, s, i) => s.getBoundingClientRect().top < H * .5 ? i : best, 0)
  if (links[now].hash !== section) { section = links[now].hash; links.forEach((a, i) => a.toggleAttribute('aria-current', i === now)) }
  return st
}

// on a phone each scene sits between the words and the buttons
function measure() {
  if (!world) return
  [...scenes, end].forEach((s, i) => {
    const p = s.querySelector('.panel'), box = p.getBoundingClientRect(), play = p.querySelector('.play')
    const kids = [...p.children].filter(c => c !== play && !c.matches('article') && c.offsetHeight)
    const from = Math.max(...kids.map(c => c.getBoundingClientRect().bottom)) - box.top + 6, to = play ? play.getBoundingClientRect().top - box.top - 6 : innerHeight - 92
    world.setSlot(i, from, to - from)
  })
}
addEventListener('resize', measure); document.fonts?.ready.then(measure); measure()

if (world) {
  world.climber('fuzz', $$('.shot .phone')); world.climber('mochi', $$('.tile')); world.climber('blob', $$('.group details'))
  let last = 0
  const tick = now => {
    const dt = Math.min((now - last) / 1000, .05); last = now
    world.frame(calm ? 0 : dt, read())
    if (!calm) requestAnimationFrame(tick)
  }
  if (calm) { // still pictures: drawn when something changes, half a second at a time while the glass is waiting
    const still = steps => { const s = read(); for (let i = steps; i--;) world.frame(.05, s, i === 0) }
    let due = 0
    const ask = steps => () => { due ||= requestAnimationFrame(() => { due = 0; still(state === 'waiting' ? 1 : steps) }) }
    addEventListener('scroll', ask(8), { passive: true }); addEventListener('resize', ask(8))
    addEventListener('click', ask(130)); addEventListener('input', ask(40))
    setInterval(() => { if (state === 'waiting') still(10) }, 500)
    still(40)
  } else requestAnimationFrame(tick)
  addEventListener('pointermove', e => world.point(e.clientX, e.clientY), { passive: true })
  addEventListener('click', e => {
    if (e.target.closest('a,button,input,label,summary,fieldset')) return
    const s = e.target.closest('.scene'); world.poke(e.clientX, e.clientY, s ? (s === end ? 6 : scenes.indexOf(s)) : null)
  })
} else { addEventListener('scroll', read, { passive: true }); read() }

// ---- the glass
const lift = $('#lift'), locked = $('.locked'), left = $('#left'), says = $('#says'), bar = $('.locked i')
const NAMES = { 30: '30 s', 1800: '30 min', 43200: '12 h', 604800: '7 days' }
function span(s) {
  s = Math.ceil(s)
  const d = Math.floor(s / 86400), h = Math.floor(s / 3600) % 24, m = Math.floor(s / 60) % 60
  return (d ? [d + ' d', h + ' h'] : h ? [h + ' h', m + ' min'] : m ? [m + ' min', s % 60 + ' s'] : [s % 60 + ' s']).join(' ')
}
function set(next, words) {
  state = next; says.textContent = words
  lift.hidden = next === 'waiting'; locked.hidden = next !== 'waiting'; lift.textContent = next === 'open' ? 'Block them again' : 'Unblock the apps'; lift.classList.toggle('go', next === 'open')
  $$('[name=delay]').forEach(r => { r.disabled = next === 'waiting' })
}
lift.onclick = () => {
  if (state === 'open') { world?.gate.block(); set('closed', 'Done. Stricter never waits.') }
  else { asked = false; world?.gate.unblock(); set('waiting', `Sure. In ${NAMES[delay]}. Here, that goes by in 10 seconds.`); $('#cancel').focus({ preventScroll: true }); if (!world) fall() }
}
$('#cancel').onclick = () => { world?.gate.cancel(); set('closed', 'There it goes. The urge got bored first.'); lift.focus({ preventScroll: true }) }
hooks.wait = f => {
  left.textContent = 'Locked for ' + span(f * delay); bar.style.transform = `scaleX(${f})`
  if (f < .45 && !asked && state === 'waiting') { asked = true; says.textContent = 'Still want it? Fuzz is getting sleepy.' }
}
hooks.open = () => { set('open', 'It’s been long enough. HaltNow never says no, it says later.'); lift.focus({ preventScroll: true }) }
function fall() { const t0 = performance.now(); const go = () => { if (state !== 'waiting') return; const f = 1 - (performance.now() - t0) / 1e4; if (f <= 0) return hooks.open(); hooks.wait(f); requestAnimationFrame(go) }; go() }
$$('[name=delay]').forEach(r => { r.onchange = () => { delay = +r.value; sound('tap'); says.textContent = delay === 30 ? 'Good for getting to know it.' : delay === 604800 ? 'A whole week. Brave.' : `${NAMES[delay]} between you and a bad idea.` } })

// ---- the day
const hour = $('#hour'), nowText = $('#now'), rows = Object.fromEntries($$('[data-p]').map(l => [l.dataset.p, l]))
hooks.hour = (h, on) => {
  if (document.activeElement !== hour || !hour.matches(':active')) hour.value = h
  nowText.textContent = `${two(h)}:${two(h % 1 * 60)}`; hour.style.setProperty('--at', h / 23.75 * 100 + '%')
  for (const k in rows) if (rows[k].classList.contains('on') !== !!on[k]) { rows[k].classList.toggle('on', !!on[k]); rows[k].lastElementChild.textContent = on[k] ? 'Blocking' : 'Waiting' }
}
const at = h => ({ home: h < 8 || h >= 20, gym: h >= 18 && h < 20, sleep: h >= 22 || h < 6.5 })
hour.oninput = () => { const h = +hour.value; world?.setHour(h); hooks.hour(h, at(h)) }

// ---- Hal
const LINES = {
  uninstall: ['Uninstall is closed right now.', 'That door again? Still closed.', 'I can do this all night, Dave.'],
  stop: ['Covering my eye. Very creative.', 'I felt that. No.', 'You climb well. The answer is no.'],
  reset: ['That’s my cable. Please don’t.', 'Tasty? It won’t help.', 'Go to bed, Dave.'],
}, tries = {}
hooks.caught = name => { const n = tries[name] = (tries[name] ?? -1) + 1; $('#hal-says').textContent = LINES[name][n % 3] }
$$('[data-trick]').forEach(b => { b.onclick = () => { sound('tap'); if (!world) hooks.caught(b.dataset.trick); else if (world.trick(b.dataset.trick)) $('#hal-says').textContent = '…' } })

// ---- Dumbphone mode, on this page
const hush = $('#hush'); let hushing = 0
function quiet(on) {
  clearInterval(hushing); root.classList.toggle('quiet', on); world?.setQuiet(on); hush.hidden = !on
  if (!on) { sound('good'); return }
  let n = 10; hush.querySelector('b').textContent = n; sound('open')
  hushing = setInterval(() => { hush.querySelector('b').textContent = --n; if (n <= 0) quiet(false) }, 1000)
}
$('#quiet').onclick = () => quiet(true)
hush.querySelector('button').onclick = () => { quiet(false); $('#quiet').focus({ preventScroll: true }) }

// ---- the real screens tilt towards the pointer
if (!calm && matchMedia('(hover: hover)').matches) $$('.shot').forEach(s => {
  s.onpointermove = e => { const r = s.getBoundingClientRect(); s.style.setProperty('--ry', ((e.clientX - r.left) / r.width - .5) * 22 + 'deg'); s.style.setProperty('--rx', -((e.clientY - r.top) / r.height - .5) * 12 + 'deg') }
  s.onpointerleave = () => { s.style.removeProperty('--ry'); s.style.removeProperty('--rx') }
})
