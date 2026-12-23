// The pages work without this file. With it, the monsters look at you, the films play and you can try things out.
// Every page loads the same scripts: each part runs only where its section is.
const $ = (s, p = document) => p.querySelector(s), $$ = (s, p = document) => [...p.querySelectorAll(s)]
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches
const two = n => String(Math.floor(n)).padStart(2, '0')
const mood = (m, v) => { if (m) m.dataset.mood = v }
const settled = () => setTimeout(() => document.documentElement.classList.add('loaded'), 300)
document.readyState === 'complete' ? settled() : addEventListener('load', settled)

// ---- what is on screen now: monsters look and blink, films play, shapes turn, only there
const near = new Set()
const seen = new IntersectionObserver(list => list.forEach(e => { e.isIntersecting ? near.add(e.target) : near.delete(e.target); if (e.target.tagName === 'VIDEO') roll(e.target) }), { rootMargin: '60px' })
const monsters = $$('.mon'); monsters.forEach(m => seen.observe(m))
let aim = 0
addEventListener('pointermove', e => {
  aim ||= requestAnimationFrame(() => {
    aim = 0
    for (const m of near) if (m.classList.contains('mon')) {
      const r = m.getBoundingClientRect(), x = e.clientX - r.left - r.width / 2, y = e.clientY - r.top - r.height * .45, d = Math.max(Math.hypot(x, y), r.width * .5)
      m.style.setProperty('--lx', (x / d).toFixed(2)); m.style.setProperty('--ly', (y / d).toFixed(2))
    }
  })
}, { passive: true })
if (!calm) {
  const blink = () => {
    const all = [...near].filter(m => m.classList.contains('mon')), m = all[Math.floor(Math.random() * all.length)]
    if (m && !document.hidden) { m.classList.add('blink'); setTimeout(() => m.classList.remove('blink'), 130) }
    setTimeout(blink, 900 + Math.random() * 1700)
  }
  setTimeout(blink, 2500)
}
let due = 0
function read() {
  due = 0
  if (!calm) document.documentElement.style.setProperty('--turn', (scrollY * .03).toFixed(1))
}
addEventListener('scroll', () => { due ||= requestAnimationFrame(read) }, { passive: true }); read()

// ---- every time you try to turn something off, for the last line of the page
let tried = 0
const attempt = () => { const t = $('#tally'); tried++; dispatchEvent(new Event('tried')); if (!t) return; t.hidden = false; t.textContent = `You tried to get around it ${tried === 1 ? 'once' : tried === 2 ? 'twice' : tried + ' times'} on this page. It’s still on.` }

// ---- the switch in the title: Hal puts it back
if ($('.big')) {
  const box = $('.big'), sw = $('button', box), nope = $('.nope', box), hal = $('.pusher', box), LINES = ['Nope.', 'Nice try.', 'Still on.', 'Not today.', 'Sorry, Dave.', 'All day long.']
  let n = 0, busy = false; const wait = ms => new Promise(r => setTimeout(r, calm ? ms / 3 : ms))
  sw.onclick = async () => {
    if (busy) return
    busy = true; box.classList.add('tried'); attempt(); sw.setAttribute('aria-checked', false); await wait(420)
    mood(hal, 'guard'); box.classList.add('up'); await wait(520)
    nope.textContent = LINES[n++ % LINES.length]; box.classList.add('push'); sw.setAttribute('aria-checked', true); await wait(260)
    mood(hal, 'happy'); await wait(1500); box.classList.remove('up', 'push'); await wait(350); busy = false
  }
}

// ---- they like being touched
document.addEventListener('pointerdown', e => {
  const m = e.target.closest?.('.mon'); if (!m || calm) return
  m.animate([{ scale: '1 1' }, { scale: '1.1 .84' }, { scale: '.95 1.08' }, { scale: '1.03 .97' }, { scale: '1 1' }], { duration: 560, easing: 'ease-out' })
  if (!m.dataset.was) { m.dataset.was = m.dataset.mood; mood(m, 'happy'); setTimeout(() => { if (m.dataset.mood === 'happy') mood(m, m.dataset.was); delete m.dataset.was }, 1300) }
  const h = document.createElement('span'); h.className = 'love'; h.style.left = e.pageX + 'px'; h.style.top = e.pageY + 'px'; h.innerHTML = '<svg viewBox="0 0 24 24"><path d="M12 20.500S3 15.300 3 9.200A4.700 4.700 0 0 1 12 7.300a4.700 4.700 0 0 1 9 1.900c0 6.100-9 11.300-9 11.300z" fill="currentColor"/></svg>'
  document.body.append(h); h.onanimationend = () => h.remove()
})

// ---- films
function roll(v) { if (near.has(v) && !v.hidden && !calm) v.play().catch(() => {}); else v.pause() }
$$('video').forEach(v => { if (calm) v.controls = true; seen.observe(v) })
const first = $('[data-loop]'); if (first) first.onended = () => setTimeout(() => roll(first), 1400)
const tabs = $$('[data-film]'), films = $$('#watch video')
function film(n, focus) {
  tabs.forEach((t, i) => { t.setAttribute('aria-selected', i === n); t.tabIndex = i === n ? 0 : -1; t.style.setProperty('--p', 0) })
  films.forEach((v, i) => { v.hidden = i !== n; if (i === n) v.currentTime = 0; roll(v) })
  if (focus) tabs[n].focus()
}
tabs.forEach((t, i) => {
  t.onclick = () => film(i)
  t.onkeydown = e => { const d = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[e.key]; if (d) { e.preventDefault(); film((i + d + tabs.length) % tabs.length, true) } }
})
films.forEach((v, i) => { v.ontimeupdate = () => tabs[i].style.setProperty('--p', v.duration ? v.currentTime / v.duration : 0); v.onended = () => { if (!calm) setTimeout(() => { if (!v.hidden) film((i + 1) % films.length) }, 900) } })
if (films.length) film(0)

// ---- the delay: chosen once, and then everything on the page that gets looser waits for it, as in the app
const NAMES = { 30: '30 seconds', 1800: '30 minutes', 43200: '12 hours', 604800: '7 days' }, LONG = 10 // seconds it takes here
let delay = 1800
const span = s => {
  s = Math.ceil(s); const d = Math.floor(s / 86400), h = Math.floor(s / 3600) % 24, m = Math.floor(s / 60) % 60
  return (d ? [d + ' d', h + ' h'] : h ? [h + ' h', m + ' min'] : m ? [m + ' min', s % 60 + ' s'] : [s + ' s']).join(' ')
}
/** Puts a "Locked for" row in host. done runs when the time is up, undo on Cancel. Returns a way to take the row away. */
function later(host, done, undo) {
  attempt()
  const row = $('.wait .locked').cloneNode(true), mine = delay, end = performance.now() + LONG * 1000, text = $('span', row), line = $('i', row)
  $$('[id]', row).forEach(e => e.removeAttribute('id')); host.append(row)
  let on = true
  const drop = () => { on = false; row.remove() }
  $('button', row).onclick = () => { drop(); undo() }
  const tick = () => {
    if (!on) return
    const f = (end - performance.now()) / 1000 / LONG
    if (f <= 0) { drop(); done(); return }
    text.textContent = 'Locked for ' + span(f * mine); line.style.transform = `scaleX(${f})`
    setTimeout(() => requestAnimationFrame(tick), calm ? 500 : 0)
  }
  tick(); $('button', row).focus({ preventScroll: true })
  return drop
}
if ($('.profile')) {
  const card = $('.profile'), sw = $('.switch', card), wait = $('.wait'), left = $('#left'), line = $('.locked>i'), says = $('#says'), fuzz = $('.perch')
  let end = 0
  function set(state, words) {
    says.textContent = words; card.classList.toggle('on', state !== 'off'); wait.hidden = state !== 'wait'; sw.disabled = state === 'wait'; sw.setAttribute('aria-checked', state !== 'off')
    $$('[name=delay]').forEach(r => { r.disabled = state === 'wait' }); if (state !== 'wait') end = 0
  }
  function tick() {
    if (!end) return
    const f = (end - performance.now()) / 1000 / LONG
    if (f <= 0) { set('off', 'It has been long enough. HaltNow never says no, it says later.'); mood(fuzz, 'happy'); sw.focus({ preventScroll: true }); return }
    left.textContent = 'Locked for ' + span(f * delay); line.style.transform = `scaleX(${f})`
    const next = f > .62 ? 'hungry' : f > .3 ? 'drowsy' : 'sleep'
    if (fuzz.dataset.mood !== next) { mood(fuzz, next); if (next === 'drowsy') says.textContent = 'Still want it? The urge is wearing off.'; if (next === 'sleep') says.textContent = 'You could just cancel now.' }
    setTimeout(() => requestAnimationFrame(tick), calm ? 500 : 0)
  }
  sw.onclick = () => {
    if (!card.classList.contains('on')) { mood(fuzz, 'calm'); return set('on', 'Back on at once. Stricter never waits.') }
    attempt(); set('wait', `It turns off in ${NAMES[delay]}.`); mood(fuzz, 'hungry'); end = performance.now() + LONG * 1000; tick(); $('#cancel').focus({ preventScroll: true })
  }
  $('#cancel').onclick = () => { set('on', 'Cancelled. The apps stay blocked.'); mood(fuzz, 'happy'); setTimeout(() => { if (!end) mood(fuzz, 'calm') }, 1600); sw.focus({ preventScroll: true }) }
  $$('[name=delay]').forEach(r => { r.onchange = () => { delay = +r.value; $$('.mine').forEach(m => { m.textContent = NAMES[delay] }); says.textContent = delay === 30 ? 'A good way to get to know it.' : delay === 604800 ? 'A whole week. Brave.' : `${NAMES[delay]} between you and a bad idea.` } })
}

// ---- the day
if ($('#day')) {
  const day = $('#day'), dial = $('#dial'), rows = Object.fromEntries($$('[data-p]').map(l => [l.dataset.p, l]))
  const SKY = [[0, '16233f'], [5, '1d2f55'], [6.5, 'ffd3b0'], [9, 'c9e9f2'], [16, 'c9e9f2'], [19, 'ffc999'], [21, '2b3560'], [24, '16233f']]
  const rgb = h => [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16))
  let hour = 7
  function show(h) {
    hour = (h + 24) % 24
    const i = SKY.findIndex(s => s[0] > hour), [a, b] = [SKY[i - 1], SKY[i]], k = (hour - a[0]) / (b[0] - a[0]), c = rgb(a[1]).map((v, j) => Math.round(v + (rgb(b[1])[j] - v) * k)), dark = c[0] * .3 + c[1] * .6 + c[2] * .1 < 128
    day.style.setProperty('--sky', `rgb(${c})`); day.style.setProperty('--on', dark ? '#eaf1ff' : '#0b3140'); day.classList.toggle('dark', dark)
    const gym = hour >= 18 && hour < 20, on = { sleep: hour >= 22 || hour < 6.5, home: hour >= 20 || hour < 8, gym }
    for (const p in rows) { rows[p].classList.toggle('on', on[p]); rows[p].lastElementChild.textContent = on[p] ? 'Blocking' : 'Waiting' }
    const text = `${two(hour)}:${two(hour % 1 * 60)}`, place = gym ? 'At the gym' : on.home ? 'At home' : 'Out'
    $('#now').textContent = text; $('#where').textContent = place; dial.style.setProperty('--deg', hour * 15 + 'deg'); dial.setAttribute('aria-valuenow', hour); dial.setAttribute('aria-valuetext', `${text}, ${place}`)
  }
  const turn = e => { const r = dial.getBoundingClientRect(), a = Math.atan2(e.clientX - r.left - r.width / 2, -(e.clientY - r.top - r.height / 2)) / Math.PI * 12; show(Math.round((a + 24) % 24 * 4) / 4) }
  dial.onpointerdown = e => { dial.setPointerCapture(e.pointerId); turn(e) }
  dial.onpointermove = e => { if (dial.hasPointerCapture(e.pointerId)) turn(e) }
  dial.onkeydown = e => { const d = { ArrowRight: .5, ArrowUp: .5, ArrowLeft: -.5, ArrowDown: -.5, PageUp: 3, PageDown: -3 }[e.key]; if (d) { e.preventDefault(); show(hour + d) } }
  show(7)
}

// ---- the block page inside a phone
function cover(page, done) {
  const ok = $('.ok', page); let n = 5
  page.hidden = false; ok.textContent = `OK (${n})`; clearInterval(page.t)
  page.t = setInterval(() => { ok.textContent = --n > 0 ? `OK (${n})` : 'OK'; if (n <= 0) clearInterval(page.t) }, 1000)
  ok.onclick = () => { if (n > 0) return; page.hidden = true; done?.() }
}

// ---- Dumbphone mode
if ($('#quiet')) {
  const box = $('#quiet'), page = $('.page', box), mins = $('#mins'); let timer = 0, drop = null
  const stop = () => { drop?.(); drop = null; $('#stop').disabled = false; clearInterval(timer); box.classList.remove('on'); $('.off', box).hidden = false; $('.dumb .on', box).hidden = true; page.hidden = true }
  $$('[data-min]').forEach(b => { b.onclick = () => {
    let n = +b.dataset.min; const step = Math.max(1, Math.round(n / 30))
    box.classList.add('on'); $('.off', box).hidden = true; $('.dumb .on', box).hidden = false; mins.textContent = n; $('#stop').focus({ preventScroll: true })
    clearInterval(timer); timer = setInterval(() => { n -= step; if (n <= 0) stop(); else mins.textContent = n }, 1000)
  } })
  $('#stop').onclick = () => {
    $('#stop').disabled = true
    drop = later($('.dumb .on', box), () => { stop(); $('[data-min]').focus({ preventScroll: true }) }, () => { drop = null; $('#stop').disabled = false; $('#stop').focus({ preventScroll: true }) })
  }
  $$('.app', box).forEach(a => { a.onclick = () => {
    if (!box.classList.contains('on') || 'keep' in a.dataset) { if (!calm) a.animate([{ transform: 'none' }, { transform: 'translateY(-14%)' }, { transform: 'none' }], { duration: 320, easing: 'ease-out' }); return }
    $('h3', page).textContent = `${a.dataset.app} is blocked`; cover(page)
  } })
}

// ---- getting rid of HaltNow
if ($('#hal')) {
  const box = $('#hal'), icon = $('.halt', box), drops = $('.drops', box), bin = $('.un', box), dialog = $('.dialog', box), page = $('.page', box), says = $('#hal-says'), hal = $('.mon', page)
  const LINES = ['That was a good try.', 'Same icon. Same answer.', 'I can do this all night, Dave.', 'You are very determined. So am I.']
  let tries = 0, x = 0, y = 0, held = false, busy = false
  icon.classList.add('idle')
  const over = () => { const a = icon.getBoundingClientRect(), b = bin.getBoundingClientRect(), cx = a.left + a.width / 2, cy = a.top + a.height * .35; return cx > b.left - 10 && cx < b.right + 14 && cy > b.top - 40 && cy < b.bottom + 24 }
  function home() { icon.classList.add('back'); icon.classList.remove('drag'); drops.classList.remove('on'); bin.classList.remove('hot'); setTimeout(() => icon.classList.remove('back'), 500) }
  function gone() {
    busy = true; attempt(); home(); dialog.hidden = false
    setTimeout(() => { dialog.hidden = true; mood(hal, 'calm'); says.textContent = LINES[tries++ % LINES.length]; $('#scene').hidden = false; cover(page, () => { busy = false; icon.focus({ preventScroll: true }) }); setTimeout(() => mood(hal, 'guard'), 1100) }, 900)
  }
  icon.onpointerdown = e => { if (busy) return; e.preventDefault(); held = true; x = e.clientX; y = e.clientY; icon.setPointerCapture(e.pointerId); icon.classList.remove('idle', 'back'); icon.classList.add('drag'); drops.classList.add('on'); says.textContent = 'Now drop it on Uninstall.' }
  icon.onpointermove = e => { if (!held) return; icon.style.setProperty('--dx', e.clientX - x + 'px'); icon.style.setProperty('--dy', e.clientY - y + 'px'); bin.classList.toggle('hot', over()) }
  icon.onpointerup = icon.onpointercancel = () => { if (!held) return; held = false; const hit = over(); if (hit) gone(); else { home(); says.textContent = 'Changed your mind? Hal approves.' } icon.style.setProperty('--dx', 0); icon.style.setProperty('--dy', 0) }
  icon.onclick = e => { if (e.detail === 0 && !busy) { icon.classList.remove('idle'); gone() } } // from the keyboard
}

// ---- who tells you no
$$('[name=guard]').forEach(r => { r.onchange = () => { $('#line').textContent = r.dataset.line; $$('.who').forEach(w => w.classList.toggle('on', w.dataset.who === r.value)) } })

// the days of a profile: adding one works at once, taking one away waits
const DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']
function week(card, host, name, say, lock) {
  const list = $$('.wk button', card), mark = () => list.forEach((b, i) => { b.setAttribute('aria-label', DAYS[i]); b.setAttribute('aria-pressed', !b.classList.contains('no')) })
  list.forEach((b, i) => {
    b.onclick = () => {
      const day = DAYS[i]
      if (b.classList.contains('no')) { b.classList.remove('no'); mark(); say(`${day} added at once. Stricter never waits.`); return }
      if (list.filter(d => !d.classList.contains('no')).length === 1) { say('That’s its last day. To stop it, use the switch.'); return }
      b.classList.add('going'); lock(true); say(`One day less is looser, so ${day} waits first.`)
      const end = words => { b.classList.remove('going'); lock(false); mark(); say(words); b.focus({ preventScroll: true }) }
      later(host, () => { b.classList.add('no'); end(`${name()} won’t run on ${day}s${b.classList.contains('today') ? ', so today it lets you through' : ''}. Tap it to add it back.`) }, () => end(`Cancelled. ${day} stays.`))
    }
  })
  mark(); return mark
}

export { week, tried, $, $$, calm, two, mood, delay, NAMES, later, cover }
