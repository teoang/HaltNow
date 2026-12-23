// Where the page itself behaves like the app: the feed, two switches, the morning after, the town, the quiz, and the whole website blocked.
import { week, tried, $, $$, calm, two, mood, later, cover } from './main.js'

const fill = r => r.style.setProperty('--p', (r.value - r.min) / (r.max - r.min))
const mix = (stops, x) => { // colours along a scale
  const n = Math.max(1, stops.findIndex(s => s[0] >= x)), [a, b] = [stops[n - 1], stops[n]], k = (x - a[0]) / (b[0] - a[0]), c = h => [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16))
  return c(a[1]).map((v, i) => Math.round(v + (c(b[1])[i] - v) * k))
}

// ---- a feed with no last page, until Hal finds one
if ($('#trap')) {
  const box = $('#trap'), feed = $('.feed', box), begin = $('.begin', box), page = $('.page', box), says = $('#trap-says'), pal = $('.pal', box), LAST = feed.children.length - 1
  const WORDS = { 3: 'That was quick. One more?', 6: 'You haven’t really picked any of these.', 9: 'Fuzzy could do this until morning.' }
  let t0 = 0, on = false, seen = 0
  const next = () => feed.scrollTo({ top: (Math.round(feed.scrollTop / feed.clientHeight) + 1) * feed.clientHeight, behavior: calm ? 'auto' : 'smooth' })
  begin.onclick = () => { on = true; seen = 0; t0 = performance.now(); feed.scrollTop = 0; feed.classList.add('on'); feed.tabIndex = 0; begin.hidden = true; feed.focus({ preventScroll: true }); mood(pal, 'hungry'); says.textContent = 'Swipe, scroll or tap. The next one is always ready.' }
  feed.onclick = () => { if (on) next() }
  feed.onscroll = () => {
    if (!on) return
    const n = Math.round(feed.scrollTop / feed.clientHeight); if (n <= seen) return
    seen = n; if (WORDS[n]) says.textContent = WORDS[n]
    if (n < LAST) return
    on = false; const s = Math.max(1, Math.round((performance.now() - t0) / 1000))
    setTimeout(() => {
      feed.classList.remove('on'); feed.tabIndex = -1; $('p', page).textContent = `${LAST + 1} videos in ${s} seconds`; mood(pal, 'drowsy')
      says.textContent = `${LAST + 1} videos in ${s} seconds, and you didn’t stop. Hal did.`
      cover(page, () => { feed.scrollTop = 0; begin.hidden = false; $('span', begin).lastChild.textContent = 'One more time'; mood(pal, 'calm') })
    }, 450)
  }
}

// ---- hours a day, days a year. It stays on the page
if ($('#hours')) {
  const r = $('#hours'), bars = $$('.months i')
  r.oninput = () => {
    const h = +r.value, d = Math.round(h * 365 / 24), t = `${Math.floor(h)} h${h % 1 ? ' 30 min' : ''}`
    fill(r); r.parentNode.dataset.v = t; r.setAttribute('aria-valuetext', t + ' a day')
    $('#days').textContent = `${d} full days a year`; $('#back').textContent = h > 1 ? 'With one hour less a day, you get 15 of them back.' : 'Hal has nothing to teach you.'
    bars.forEach((b, i) => b.style.setProperty('--f', Math.min(1, Math.max(0, d / 365 * 12 - i))))
  }
  r.oninput()
}

// ---- two switches
if ($('#duel')) {
  const [a, b] = [$('.side-a'), $('.side-b')], sa = $('.switch', a), sb = $('.switch', b), pa = $('p', a), pb = $('p', b)
  const put = (box, s, on) => { s.setAttribute('aria-checked', on); box.classList.toggle('on', on) }
  sa.onclick = () => { const on = sa.getAttribute('aria-checked') !== 'true'; put(a, sa, on); pa.textContent = on ? 'Back on. Until the next weak moment.' : 'Off. One tap, and everything is back.' }
  sb.onclick = () => {
    if (sb.getAttribute('aria-checked') !== 'true') { put(b, sb, true); pb.textContent = 'Back on at once.'; return }
    sb.disabled = true; pb.textContent = 'Still on. It will turn off, just not now.'
    const free = () => { sb.disabled = false; sb.focus({ preventScroll: true }) }
    later($('.hold', b), () => { put(b, sb, false); pb.textContent = 'Off, because you still wanted it after the wait.'; free() }, () => { pb.textContent = 'You changed your mind. That’s what the wait is for.'; free() })
  }
}

// ---- from 23:40 to the morning after
if ($('#morning')) {
  const box = $('#morning'), r = $('#night'), m = $('.bed .mon', box), bubble = $('.bubble', box)
  const LINES = [[0, 'Just turn it off. One video.', 'hungry'], [25, 'Come on. I’m an adult.', 'hungry'], [60, 'Fine. I’ll wait for it.', 'drowsy'], [100, 'Zzz', 'sleep'], [430, 'Hm? What did I ask for?', 'drowsy'], [465, 'Oh. Cancel that, please.', 'calm'], [490, 'Slept great. Thanks, me.', 'happy']]
  r.oninput = () => {
    const v = +r.value, at = (23 * 60 + 40 + v) % 1440, [, line, mo] = LINES.findLast(l => l[0] <= v), left = 720 - v, c = mix([[0, '1b2247'], [330, '1b2247'], [420, '8d6f9c'], [465, 'ffc79a'], [500, 'ffe2b0']], v), sky = mix([[0, '0c1230'], [330, '131b42'], [420, 'c77f8f'], [465, 'ffb27a'], [500, '9fdcf0']], v)
    const light = c[0] * .3 + c[1] * .6 + c[2] * .1 > 140, clock = `${two(at / 60)}:${two(at % 60)}`
    box.style.setProperty('--room', `rgb(${c})`); box.style.setProperty('--sky', `rgb(${sky})`); box.style.setProperty('--n', v / 500); box.classList.toggle('light', light)
    $('#night-at').textContent = clock; $('#night-says').textContent = bubble.textContent = line; if (m.dataset.mood !== mo) mood(m, mo)
    $('#night-left').textContent = v >= 465 ? 'Cancelled. HaltNow is still on' : `Turning off in ${Math.floor(left / 60)} h${left % 60 ? ` ${left % 60} min` : ''}`
    fill(r); r.parentNode.dataset.v = clock; r.setAttribute('aria-valuetext', `${clock}. ${line}`); box.classList.toggle('up', v >= 465)
  }
  r.oninput()
}

// ---- the town: a profile starts when you get to its place
if ($('.map')) {
  const map = $('.map'), me = $('.me', map), says = $('#town-says'), spots = $$('.spot', map), apps = $$('.town [data-n]')
  const RULES = { home: ['At home, House mode blocks 3 apps.', ['Video', 'Feed', 'Arcade']], work: ['At the office, Work blocks 6 apps.', ['Video', 'Gallery', 'Feed', 'Shop', 'Arcade', 'News']], gym: ['At the gym, only music is left.', ['Video', 'Gallery', 'Feed', 'Mail', 'Shop', 'Arcade', 'News']] }
  let x = 17, y = 62, here = null, held = false
  const go = (nx, ny) => {
    x = Math.min(96, Math.max(4, nx)); y = Math.min(92, Math.max(12, ny)); me.style.left = x + '%'; me.style.top = y + '%'
    const b = map.getBoundingClientRect(), near = spots.find(s => Math.hypot((parseFloat(s.style.left) - x) / 100 * b.width, (parseFloat(s.style.top) - y) / 100 * b.height) < $('i', s).offsetWidth / 2), k = near?.dataset.spot || 'out'
    if (k === here) return
    here = k; const [text, off] = RULES[k] || ['On the way, every app is open.', []]
    says.textContent = text; spots.forEach(s => s.classList.toggle('on', s === near)); apps.forEach(a => a.classList.toggle('dim', off.includes(a.dataset.n))); mood($('.mon', me), k === 'out' ? 'happy' : 'calm')
  }
  const at = e => { const b = map.getBoundingClientRect(); go((e.clientX - b.left) / b.width * 100, (e.clientY - b.top) / b.height * 100 + 4) }
  me.onpointerdown = e => { held = true; me.setPointerCapture(e.pointerId); me.classList.add('held') }
  me.onpointermove = e => { if (held) at(e) }
  me.onpointerup = me.onpointercancel = () => { held = false; me.classList.remove('held') }
  spots.forEach(s => { s.onclick = () => go(parseFloat(s.style.left), parseFloat(s.style.top)) })
  go(x, y)
}

// ---- three taps, one profile, drawn like the cards of the app
if ($('#quiz')) {
  const box = $('#quiz'), steps = $$('[data-q]', box), dots = $$('.dots i', box), ready = $('.ready', box), card = $('.pcard', box), pal = $('.pal', box), name = $('.top b', card), pic = $('img', card), days = $$('.wk button', card), bars = $$('.hours u', card)
  const SAY = { what: { video: '3 apps', feed: '4 apps', game: 'All games', all: 'All apps except 3' }, when: { night: '', work: '', any: 'Always while on' }, where: { home: 'Only at Home', office: 'Only at Office', any: 'Anywhere' } }
  const HINT = { what: 'Which apps?', when: 'When?', where: 'Where?' }, HOURS = { night: [[0, 6.5], [22, 24]], work: [[8.5, 12.5], [13.5, 17.5]] }, tog = $('.tog', card), rest = $('.rest', card), says = $('.tells', box), FIRST = 'It’s on. Try to turn it off.', host = card
  let got = {}, state = 'on', timer = 0
  // on works at once; off, a pause and one day less wait for the delay, and a pause ends by itself
  const put = (s, words) => {
    state = s; clearTimeout(timer); const full = Object.keys(got).length === 3, on = full && (s === 'on' || s === 'wait')
    tog.setAttribute('aria-checked', on); tog.disabled = rest.disabled = !full || s === 'wait'; rest.hidden = s === 'off'; days.forEach(d => { d.disabled = !full || s !== 'on' })
    card.classList.toggle('off', full && !on); card.classList.toggle('active', on && !HOURS[got.when]); says.textContent = words; mood(pal, !full ? 'calm' : s === 'wait' ? 'hungry' : 'happy')
  }
  const loosen = (button, done) => { put('wait', 'Looser, so it waits for your delay first.'); later(host, () => { done(); button.focus({ preventScroll: true }) }, () => { put('on', 'Cancelled. It never stopped.'); button.focus({ preventScroll: true }) }) }
  const back = () => put('on', 'Back on at once. Stricter never waits.')
  tog.onclick = () => state === 'on' ? loosen(tog, () => put('off', 'Off. Turning it back on never waits.')) : back()
  rest.onclick = () => state === 'on' ? loosen(rest, () => { put('rest', 'Paused. It starts again by itself.'); timer = setTimeout(() => put('on', 'Time’s up. It started again by itself.'), 9000) }) : back()
  const mark = week(card, host, () => name.textContent, words => { says.textContent = words }, on => put(on ? 'wait' : 'on', ''))
  const now = new Date(); days[now.getDay()].classList.add('today'); $('.hours s', card).style.left = (now.getHours() + now.getMinutes() / 60) / .24 + '%'
  const draw = focus => {
    const n = Object.keys(got).length, set = HOURS[got.when]
    steps.forEach((s, i) => { s.hidden = i !== n }); ready.hidden = n < 3; dots.forEach((d, i) => d.classList.toggle('on', i < n)); card.classList.toggle('timed', !!set)
    for (const k in HINT) { const s = $(`[data-r=${k}]`, card); s.classList.toggle('on', k in got); $('em', s).textContent = k in got ? SAY[k][got[k]] : HINT[k] }
    const kind = got.when === 'night' ? ['Sleep time', 'sleep'] : got.when === 'work' || got.where === 'office' ? ['Deep work', 'work'] : got.where === 'home' ? ['House mode', 'home'] : ['New profile', 'new']
    name.textContent = kind[0]; pic.src = `img/emoji-${kind[1]}.webp`; days.forEach((d, i) => d.classList.toggle('no', got.when === 'work' && (i === 0 || i === 6)))
    bars.forEach((b, i) => { const [x, y] = set?.[i] || [0, 0]; b.style.left = x / .24 + '%'; b.style.width = (y - x) / .24 + '%' }); tog.setAttribute('aria-label', name.textContent); rest.setAttribute('aria-label', 'Pause ' + name.textContent); mark(); put('on', n < 3 ? '' : set ? 'It’s on. Try to turn it off, or take a day away.' : FIRST)
    if (focus) (n < 3 ? $('button', steps[n]) : $('.cta', ready)).focus({ preventScroll: true })
  }
  steps.forEach(s => $$('button', s).forEach(b => { b.onclick = () => { got[s.dataset.q] = b.dataset.a; draw(true) } }))
  $('#again').onclick = () => { $('.locked button', card)?.click(); got = {}; draw(true) }; draw()
}

// ---- ten seconds of not doing it
if ($('#urge')) {
  const box = $('#urge'), b = $('#hold'), says = $('#urge-says'), m = $('.mon', b), label = $('span', b), TIME = 10000
  let left = 1, held = false, last = 0, done = false
  const step = t => {
    const dt = Math.min(100, t - last); last = t
    if (held) left = Math.max(0, left - dt / TIME); else if (!done) left = Math.min(1, left + dt / 4000)
    box.style.setProperty('--want', left)
    if (held && !done) {
      const s = (1 - left) * 10; says.textContent = s < 2.5 ? 'Breathe in.' : s < 5 ? 'Breathe out. It’s already smaller.' : s < 7.5 ? 'And in again.' : 'Almost gone.'
      const mo = left > .6 ? 'hungry' : left > .25 ? 'calm' : 'drowsy'; if (m.dataset.mood !== mo) mood(m, mo)
      if (!left) { done = true; held = false; box.classList.remove('held'); mood(m, 'happy'); label.textContent = 'Again'; says.textContent = 'Gone. That’s all a delay does: it holds you until this happens.'; return }
    }
    if (held || left < 1) requestAnimationFrame(step)
  }
  const start = () => { if (held) return; const idle = left === 1 || done; if (done) { done = false; left = 1; label.textContent = 'Hold me' } held = true; box.classList.add('held'); if (idle) { last = performance.now(); requestAnimationFrame(step) } }
  const stop = () => { if (!held) return; held = false; box.classList.remove('held'); mood(m, 'hungry'); says.textContent = 'It comes back if you let go. Try once more.' }
  b.onpointerdown = e => { b.setPointerCapture(e.pointerId); start() }; b.onpointerup = b.onpointercancel = stop; b.oncontextmenu = e => e.preventDefault()
  b.onkeydown = e => { if (e.key === ' ' || e.key === 'Enter') { e.preventDefault(); start() } }; b.onkeyup = stop; b.onblur = stop
}

// ---- notifications over what you read, until a profile starts
if ($('#noise')) {
  const box = $('#noise'), desk = $('.desk', box), list = $$('.pings li', box), s = $('#hush'), SPOTS = [[2, 4], [52, 30], [18, 58], [58, 2], [4, 36], [44, 66], [26, 14], [60, 50], [10, 74]]
  let n = 0, timer = 0, seen = false
  const quiet = () => s.getAttribute('aria-checked') === 'true'
  const ping = () => { const li = list[n % list.length], [x, y] = SPOTS[n % SPOTS.length]; li.classList.remove('in'); li.offsetWidth; li.style.left = (innerWidth < 900 ? x / 5 : x) + '%'; li.style.top = y + '%'; li.style.zIndex = ++n; li.classList.add('in'); if (n > 6) list[(n - 7) % list.length].classList.remove('in') }
  const run = () => { clearInterval(timer); if (seen && !quiet()) { if (calm) { while (n < 5) ping() } else { ping(); timer = setInterval(ping, 850) } } }
  new IntersectionObserver(l => { seen = l.at(-1).isIntersecting; run() }, { threshold: .35 }).observe(desk)
  const set = on => { s.disabled = false; s.setAttribute('aria-checked', on); box.classList.toggle('on', on); if (on) { clearInterval(timer); list.forEach(l => l.classList.remove('in')) } else { n = 0; run() } }
  s.onclick = () => {
    if (!quiet()) return set(true)
    s.disabled = true; later($('.who-on', box), () => { set(false); s.focus({ preventScroll: true }) }, () => { s.disabled = false; s.focus({ preventScroll: true }) })
  }
}

// ---- after eleven at night (or with ?night) the monsters wear a nightcap
{
  const h = new Date().getHours()
  if (h >= 23 || h < 6 || new URLSearchParams(location.search).has('night')) {
    const AT = { blob: 'translate(100 46)', fuzz: 'translate(100 48) scale(.95)', hal: 'translate(100 32) scale(1.1)', mochi: 'translate(60 54) rotate(-14) scale(.66)' }
    $$('#top .mon, .pagehead .mon, .crowd .mon').forEach(m => {
      const g = document.createElementNS('http://www.w3.org/2000/svg', 'g'); g.setAttribute('transform', AT[['blob', 'fuzz', 'hal', 'mochi'].find(k => m.classList.contains(k))])
      g.innerHTML = '<path d="M-44 0C-38-38-14-62 20-60C48-58 66-38 70-8C54-26 46-28 40-24Q44-12 44 0Z" fill="#33508F"/><path d="M-24-32Q4-40 36-28M-6-52Q12-54 34-46" fill="none" stroke="#AEBCFF" stroke-width="7" stroke-linecap="round"/><circle cx="70" cy="-2" r="12" fill="#fff6e4"/><rect x="-52" y="-9" width="104" height="19" rx="9.500" fill="#fff6e4"/>'
      m.append(g); if (!m.classList.contains('pusher')) mood(m, 'drowsy')
    })
    const awake = $('.awake'); if (awake) awake.hidden = false
  }
}

// ---- a postcard of your visit, drawn here and never sent
if ($('.post-card')) {
  const box = $('.post-card'), c = $('#postcard'), x = c.getContext('2d'), save = $('#save-card'), share = $('#share-card'); let turn = 0
  const picture = m => { // the monster as a picture: what CSS does to it has to be written down first
    const k = m.cloneNode(true), a = $$('*', m), b = $$('*', k)
    a.forEach((e, i) => { const s = getComputedStyle(e); if (s.opacity !== '1' && e.matches('.m,.arc')) b[i].setAttribute('opacity', s.opacity); if (s.transform !== 'none') b[i].setAttribute('transform', s.transform); if (e.matches('.m,.arc')) b[i].removeAttribute('class') })
    k.setAttribute('width', 900); k.setAttribute('height', 900); k.setAttribute('xmlns', 'http://www.w3.org/2000/svg'); k.removeAttribute('style')
    const im = new Image(); im.src = 'data:image/svg+xml,' + encodeURIComponent(new XMLSerializer().serializeToString(k)); return im.decode().then(() => im)
  }
  async function draw() {
    // the monster chosen in Features, or Hal on the pages where nobody is chosen
    const mine = ++turn, who = $('[name=guard]:checked'), name = who ? who.parentNode.textContent.trim() : 'Hal', im = await picture(who ? $(`.who[data-who=${who.value}] .mon`) : $('.crowd .hal')); await document.fonts.ready
    if (mine !== turn) return
    const font = (w, s) => { x.font = `${w} ${s}px "Google Sans Flex", sans-serif` }, n = tried
    x.fillStyle = '#a6dba0'; x.fillRect(0, 0, 1200, 750); x.save(); x.translate(890, 480); x.fillStyle = '#96cc91'; x.beginPath()
    for (let i = 0; i <= 360; i++) { const r = 400 + 16 * Math.cos(i * Math.PI / 10), t = i * Math.PI / 180; x.lineTo(r * Math.cos(t), r * Math.sin(t)) }
    x.fill(); x.restore(); x.drawImage(im, 600, 190, 590, 590)
    x.fillStyle = '#0a2a0e'; x.textBaseline = 'alphabetic'; x.letterSpacing = '-3px'; font(700, 92); x.fillText(name, 70, 170); x.fillText('stopped me', 70, 268)
    x.letterSpacing = '-10px'; font(800, 250); x.fillText(n, 58, 505); const w = x.measureText(n).width; x.letterSpacing = '-2px'; font(700, 70); x.fillText(n === 1 ? 'time' : 'times', 84 + w, 505)
    x.letterSpacing = '0px'; font(600, 32); x.fillText('The blocker you can’t just turn off', 70, 625, 500); font(500, 28); x.fillText('teoang.github.io/HaltNow', 70, 672)
    c.setAttribute('aria-label', `Postcard: ${name} stopped me ${n} ${n === 1 ? 'time' : 'times'}`); box.hidden = false
  }
  const file = () => new Promise(r => c.toBlob(b => r(new File([b], 'haltnow-postcard.png', { type: 'image/png' })), 'image/png'))
  addEventListener('tried', () => setTimeout(draw)); $$('[name=guard]').forEach(r => r.addEventListener('change', () => { if (tried) draw() }))
  save.onclick = async () => { const a = document.createElement('a'); a.href = URL.createObjectURL(await file()); a.download = 'haltnow-postcard.png'; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000) }
  share.hidden = !(navigator.canShare && matchMedia('(pointer:coarse)').matches && navigator.canShare({ files: [new File([''], 'a.png', { type: 'image/png' })] }))
  share.onclick = async () => { try { await navigator.share({ files: [await file()], url: 'https://teoang.github.io/HaltNow/' }) } catch {} }
}

// ---- the whole website, blocked for five seconds
if ($('#closed')) {
  const d = $('#closed'), ok = $('.ok', d), open = $('#block-site'); let n = 0, t = 0
  open.onclick = () => {
    n = 5; ok.textContent = 'OK (5)'; d.showModal(); document.documentElement.classList.add('shut-in'); clearInterval(t)
    t = setInterval(() => { ok.textContent = --n > 0 ? `OK (${n})` : 'OK'; if (n <= 0) clearInterval(t) }, 1000)
  }
  ok.onclick = () => { if (n <= 0) d.close() }
  d.oncancel = e => { if (n > 0) e.preventDefault() }
  d.onclose = () => { clearInterval(t); document.documentElement.classList.remove('shut-in'); open.lastChild.textContent = 'Block it again' }
}

// ---- the whole website in Dumbphone mode, for twenty seconds: only the words are left
if ($('#mute-site')) {
  const b = $('#mute-site'), bar = $('#dumbbar'), root = document.documentElement
  b.onclick = () => {
    let n = 20; root.classList.add('mute'); bar.hidden = false; $('#dumb-s').textContent = n; b.disabled = true; b.textContent = 'Only words are left. Scroll around'; $$('video').forEach(v => v.pause())
    const t = setInterval(() => { $('#dumb-s').textContent = --n; if (n > 0) return; clearInterval(t); root.classList.remove('mute'); bar.hidden = true; b.disabled = false; b.textContent = 'Do it again'; $$('video').forEach(v => { if (!calm && !v.hidden && v.offsetParent && v.getBoundingClientRect().top < innerHeight && v.getBoundingClientRect().bottom > 0) v.play().catch(() => {}) }) }, 1000)
  }
}

// ---- the message for your own coding agent
if ($('#copy')) {
  const b = $('#copy'), text = $$('#prompt p').map(p => p.textContent).join('\n\n'), was = b.textContent
  b.onclick = async () => {
    try { await navigator.clipboard.writeText(text); b.textContent = 'Copied' } catch { getSelection().selectAllChildren($('#prompt')); b.textContent = 'Selected, now copy it' }
    setTimeout(() => { b.textContent = was }, 2500)
  }
}
