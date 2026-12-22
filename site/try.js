// Where the page itself behaves like the app: the feed, two switches, the morning after, the town, the quiz, and the whole website blocked.
import { $, $$, calm, two, mood, later, cover } from './main.js'

const fill = r => r.style.setProperty('--p', (r.value - r.min) / (r.max - r.min))
const mix = (stops, x) => { // colours along a scale
  const n = Math.max(1, stops.findIndex(s => s[0] >= x)), [a, b] = [stops[n - 1], stops[n]], k = (x - a[0]) / (b[0] - a[0]), c = h => [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16))
  return c(a[1]).map((v, i) => Math.round(v + (c(b[1])[i] - v) * k))
}

// ---- a feed with no last page, until Hal finds one
{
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
{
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
{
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
{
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
{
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

// ---- three taps, one profile
{
  const box = $('#quiz'), steps = $$('[data-q]', box), dots = $$('.dots i', box), ready = $('.ready', box), card = $('.card', box), pal = $('.pal', box), name = $('.row b', card), pic = $('img', card), days = $$('.week i', card)
  const SAY = { what: { video: 'Video apps', feed: 'Social feeds', game: 'Every game', all: 'All apps, except calls and maps' }, when: { night: 'Every night, 22:00 to 06:30', work: 'Monday to Friday, 9:00 to 18:00', any: 'Always' }, where: { home: 'Only at home', office: 'Only at the office', any: 'Anywhere' } }
  const HINT = { what: 'Which apps?', when: 'When?', where: 'Where?' }; let got = {}
  const draw = focus => {
    const n = Object.keys(got).length
    steps.forEach((s, i) => { s.hidden = i !== n }); ready.hidden = n < 3; dots.forEach((d, i) => d.classList.toggle('on', i < n)); card.classList.toggle('done', n === 3)
    for (const k in HINT) { const row = $(`[data-r=${k}]`, card); row.classList.toggle('on', k in got); $('dd', row).textContent = k in got ? SAY[k][got[k]] : HINT[k] }
    const kind = got.when === 'night' ? ['Sleep time', 'sleep'] : got.when === 'work' || got.where === 'office' ? ['Work', 'work'] : got.where === 'home' ? ['House mode', 'home'] : got.when ? ['All day', 'home'] : ['New profile', 'home']
    name.textContent = kind[0]; pic.src = `img/emoji-${kind[1]}.webp`; days.forEach((d, i) => d.classList.toggle('on', !!got.when && (got.when !== 'work' || (i > 0 && i < 6)))); mood(pal, n === 3 ? 'happy' : 'calm')
    if (focus) (n < 3 ? $('button', steps[n]) : $('.cta', ready)).focus({ preventScroll: true })
  }
  steps.forEach(s => $$('button', s).forEach(b => { b.onclick = () => { got[s.dataset.q] = b.dataset.a; draw(true) } }))
  $('#again').onclick = () => { got = {}; draw(true) }; draw()
}

// ---- the whole website, blocked for five seconds
{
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
{
  const b = $('#mute-site'), bar = $('#dumbbar'), root = document.documentElement
  b.onclick = () => {
    let n = 20; root.classList.add('mute'); bar.hidden = false; $('#dumb-s').textContent = n; b.disabled = true; b.textContent = 'Only words are left. Scroll around'; $$('video').forEach(v => v.pause())
    const t = setInterval(() => { $('#dumb-s').textContent = --n; if (n > 0) return; clearInterval(t); root.classList.remove('mute'); bar.hidden = true; b.disabled = false; b.textContent = 'Do it again'; $$('video').forEach(v => { if (!calm && !v.hidden && v.offsetParent && v.getBoundingClientRect().top < innerHeight && v.getBoundingClientRect().bottom > 0) v.play().catch(() => {}) }) }, 1000)
  }
}

// ---- the message for your own coding agent
{
  const b = $('#copy'), text = $$('#prompt p').map(p => p.textContent).join('\n\n'), was = b.textContent
  b.onclick = async () => {
    try { await navigator.clipboard.writeText(text); b.textContent = 'Copied' } catch { getSelection().selectAllChildren($('#prompt')); b.textContent = 'Selected, now copy it' }
    setTimeout(() => { b.textContent = was }, 2500)
  }
}
