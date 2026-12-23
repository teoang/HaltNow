// Pause, emergency, vacation, and the smaller toys below them.
import { week, $, $$, calm, two, mood, delay, NAMES, later, cover } from './main.js'

const hop = a => { if (!calm) a.animate([{ transform: 'none' }, { transform: 'translateY(-14%)' }, { transform: 'none' }], { duration: 320, easing: 'ease-out' }) }

// ---- pause one profile. It's 22:41 on this phone; a pause counts from its start, and has to wait for the delay like in the app
if ($('.pause')) {
  const box = $('.pause'), card = $('.live', box), sub = $('p', card), button = $('.pz', box), veil = $('.veil', box), says = $('#pause-says'), pal = $('.pal', box)
  const NOW = 22 * 60 + 41, LATER = 24 * 60 + 20 * 60, RULE = sub.textContent
  let len = 60, start = NOW, state = 'on', timer = 0
  const clock = m => `${two(m / 60 % 24)}:${two(m % 60)}`, day = m => m < 1440 ? 'Today' : 'Tomorrow'
  const show = () => { $('#from b').textContent = start === NOW ? 'Now' : `Tomorrow, ${clock(start)}`; $('#until').textContent = `${day(start + len)}, ${clock(start + len)}`; $$('[data-len]', box).forEach(b => b.setAttribute('aria-pressed', +b.dataset.len === len)) }
  const tog = $('.tog', card)
  const set = (s, text, words) => { state = s; card.dataset.s = s === 'off' ? 'rest' : s; tog.setAttribute('aria-checked', s === 'on' || s === 'wait'); tog.disabled = s === 'wait'; sub.textContent = text; says.textContent = words; button.setAttribute('aria-label', s === 'rest' || s === 'off' ? 'Resume House mode' : 'Pause House mode'); button.disabled = s === 'wait'; clearTimeout(timer) }
  const close = () => { veil.classList.add('out'); setTimeout(() => { veil.hidden = true; veil.classList.remove('out') }, calm ? 0 : 220) }
  button.onclick = () => {
    if (state === 'rest' || state === 'off') { set('on', RULE, 'Back on at once. Stricter never waits.'); mood(pal, 'calm'); return }
    veil.hidden = false; show(); $('[aria-pressed=true]', veil).focus({ preventScroll: true })
  }
  // the switches: on works at once, off waits
  tog.onclick = () => {
    if (state !== 'on') { set('on', RULE, 'Back on at once. Stricter never waits.'); mood(pal, 'calm'); return }
    set('wait', RULE, 'Looser, so it waits first. Still need it?'); mood(pal, 'hungry')
    later(card, () => { set('off', 'Off', 'Off. Turning it back on never waits.'); mood(pal, 'happy'); tog.focus({ preventScroll: true }) }, () => { set('on', RULE, 'Cancelled. House mode never stopped.'); mood(pal, 'calm'); tog.focus({ preventScroll: true }) })
  }
  $$('.hn-card:not(.live)', box).forEach(c => {
    const t = $('.tog', c), n = t.getAttribute('aria-label'), say = words => { says.textContent = words }
    const lock = on => { t.disabled = on; $$('.wk button', c).forEach(d => { d.disabled = on || c.classList.contains('off') }) }
    const put = (on, words) => { t.setAttribute('aria-checked', on); c.classList.toggle('off', !on); lock(false); say(words) }
    week(c, c, () => n, say, lock)
    t.onclick = () => {
      if (t.getAttribute('aria-checked') !== 'true') return put(true, 'Back on at once. Stricter never waits.')
      lock(true); say('Looser, so it waits first. Still need it?')
      later(c, () => { put(false, `${n} is off. Turning it back on never waits.`); t.focus({ preventScroll: true }) }, () => { put(true, `Cancelled. ${n} never stopped.`); t.focus({ preventScroll: true }) })
    }
  })
  $$('[data-len]', box).forEach(b => { b.onclick = () => { len = +b.dataset.len; show() } })
  $('#from').onclick = () => { start = start === NOW ? LATER : NOW; show() }
  $('.no', box).onclick = () => { close(); button.focus({ preventScroll: true }) }
  $('.yes', box).onclick = () => {
    close()
    const wait = delay / 60, end = start + len
    if (end - NOW <= wait) {
      says.textContent = start === NOW ? `Your delay is ${NAMES[delay]}, so this pause would be over before it starts. Pick a later start.` : `Even tomorrow is too soon with a delay of ${NAMES[delay]}.`
      button.focus({ preventScroll: true }); return
    }
    const soon = start - NOW <= wait, text = soon ? `Paused until ${clock(end)}` : `Paused ${clock(start)} to ${clock(end)}, tomorrow`
    set('wait', RULE, 'Looser, so it waits first. Still need it?'); mood(pal, 'hungry')
    later(card, () => {
      set('rest', text, soon ? 'Paused. You can end it early whenever you like.' : 'Planned for tomorrow. You can cancel it whenever you like.'); mood(pal, 'happy'); button.focus({ preventScroll: true })
      timer = setTimeout(() => { set('on', RULE, 'Time’s up. It started again by itself.'); mood(pal, 'calm') }, 9000)
    }, () => { set('on', RULE, 'Cancelled. House mode never stopped.'); mood(pal, 'calm'); button.focus({ preventScroll: true }) })
  }
}

// ---- twenty seconds, in real time
if ($('.crisis')) {
  const box = $('.crisis'), page = $('.page', box), reel = $('.reel', box), pill = $('.pill span', box), red = $('#sos'), says = $('#sos-says'), pal = $('.pal', box)
  let rest = 0, timer = 0, name = 'Video'
  const block = () => { $('h3', page).textContent = `${name} is blocked`; cover(page, () => { says.textContent = 'Closed. Try opening an app.' }) }
  const label = () => { red.disabled = rest > 0; red.textContent = rest > 0 ? `Emergency mode, ${Math.floor(rest / 60)} h ${rest % 60} min left` : 'Emergency mode (20 s)' }
  page.hidden = false; $('.ok', page).textContent = 'OK'; $('.ok', page).onclick = () => { page.hidden = true; says.textContent = 'Closed. Try opening an app.' }
  red.onclick = () => {
    let n = 20; page.hidden = true; reel.hidden = false; pill.textContent = '20 s'; mood(pal, 'hungry'); says.textContent = 'Everything is open. Quick!'; clearInterval(timer)
    timer = setInterval(() => {
      pill.textContent = --n + ' s'; if (n === 8) says.textContent = 'Did you find what you needed?'; reel.classList.toggle('last', n <= 5)
      if (n > 0) return
      clearInterval(timer); reel.hidden = true; reel.classList.remove('last'); rest = 359; label(); name = 'Video'; block(); mood(pal, 'drowsy'); says.textContent = 'That was it. The next one is hours away.'
      timer = setInterval(() => { rest = Math.max(0, rest - 9); label(); if (!rest) { clearInterval(timer); mood(pal, 'calm'); says.textContent = 'Six hours later, it’s there again.' } }, 500) // six hours in twenty seconds
    }, 1000)
  }
  $$('.app', box).forEach(a => { a.onclick = () => { if ('keep' in a.dataset) return hop(a); name = a.dataset.app; block(); label(); says.textContent = rest ? 'Too soon for another emergency.' : 'Press the red one.' } })
}

// ---- vacation: every profile, between two dates
if ($('.trip')) {
  const box = $('.trip'), grid = $('.days', box), go = $('#leave'), out = $('#range'), days = $$('[data-d]', grid), crew = $$('.tan .mon', box)
  let a = 10, b = 18, held = false, half = false, state = 'home', drop = null
  const show = () => { const [x, y] = [Math.min(a, b), Math.max(a, b)]; days.forEach(e => { const d = +e.dataset.d; e.className = d < x || d > y ? '' : 'in' + (d === x ? ' first' : '') + (d === y ? ' last' : ''); e.setAttribute('aria-pressed', d >= x && d <= y) }); out.textContent = x === y ? `${x} July, one day` : `${x} to ${y} July, ${y - x + 1} days` }
  const at = e => document.elementFromPoint(e.clientX, e.clientY)?.closest('.days [data-d]')
  grid.onpointerdown = e => { const d = at(e); if (!d || state !== 'home') return; held = true; half = false; a = b = +d.dataset.d; grid.setPointerCapture(e.pointerId); show() }
  grid.onpointermove = e => { if (!held) return; const d = at(e); if (d && +d.dataset.d !== b) { b = +d.dataset.d; show() } }
  grid.onpointerup = grid.onpointercancel = () => { held = false }
  days.forEach(d => { d.onclick = e => { if (e.detail || state !== 'home') return; if (half) b = +d.dataset.d; else a = b = +d.dataset.d; half = !half; show() } }) // keyboard: first day, then last day
  const set = s => { state = s; box.classList.toggle('away', s === 'away'); go.textContent = s === 'away' ? 'Come home early' : 'Start Vacation mode'; go.disabled = s === 'wait'; crew.forEach(m => mood(m, s === 'away' ? 'happy' : 'drowsy')); if (s === 'home') show() }
  go.onclick = () => {
    if (state === 'away') { set('home'); return }
    set('wait'); drop = later($('.leave', box), () => { set('away'); go.focus({ preventScroll: true }); if (innerWidth < 900 && box.getBoundingClientRect().bottom > 0 && box.getBoundingClientRect().top < innerHeight) $('.beach', box).scrollIntoView({ block: 'center', behavior: calm ? 'auto' : 'smooth' }) }, () => { set('home'); go.focus({ preventScroll: true }) })
  }
  show()
}

// ---- one more video
if ($('.limit')) {
  const box = $('.limit'), deck = $('.deck', box), shut = $('.shut', box), out = $('output', box), more = $('#more-clips'); let n = 1
  const WORDS = ['One more video', 'Just one more', 'Okay, the last one', 'This one is short', 'Really the last one']
  const show = () => { const used = n * 5; deck.style.setProperty('--n', n - 1); out.textContent = `${used} of 30 min`; box.style.setProperty('--used', used / 30); shut.hidden = used < 30; box.classList.toggle('done', used >= 30); more.textContent = used >= 30 ? 'Wait until tomorrow' : WORDS[n - 1] }
  more.onclick = () => { n = n >= 6 ? 1 : n + 1; show() }; show()
}

// ---- parts of apps
$$('.parts .switch').forEach(s => { s.onclick = () => {
  if (s.getAttribute('aria-checked') !== 'true') { s.setAttribute('aria-checked', true); return }
  const ready = () => { s.disabled = false; s.focus({ preventScroll: true }) }
  s.disabled = true; later(s.closest('li'), () => { s.setAttribute('aria-checked', false); ready() }, ready)
} })

// ---- websites: what you type stays here, nothing is opened or sent
if ($('.url')) {
  const box = $('.url'), input = $('#url'), tag = $('em', box)
  const check = () => {
    const t = input.value.trim().toLowerCase().replace(/^https?:\/\//, ''), [host, ...path] = t.split('/'), is = d => host === d || host.endsWith('.' + d)
    const no = is('reddit.com') || (is('youtube.com') && /^shorts(\W|$)/.test(path.join('/')))
    box.dataset.v = no ? 'no' : /\.[a-z]{2,}$/.test(host) ? 'yes' : ''; tag.textContent = no ? 'Blocked' : box.dataset.v ? 'Opens' : 'Keep typing'
  }
  input.oninput = check; $$('.tries button').forEach(b => { b.onclick = () => { input.value = b.textContent; check() } }); check()
}

// ---- new apps
if ($('.rack')) {
  const rack = $('.rack'), get = $('#install'), NEW = [['Candy Pop', '#E0567A'], ['Clips', '#23262B'], ['Swipe', '#D9822B'], ['Farm Story', '#3E9A57'], ['Deals', '#7C5CD6']]; let n = 0
  get.onclick = () => {
    const [name, c] = NEW[n++ % NEW.length], row = document.createElement('div'); row.className = 'got'
    row.innerHTML = `<i style="background:${c}">${name[0]}</i><div><b>${name}</b><small>Blocked</small></div><button type="button">Allow</button>`
    rack.prepend(row); while (rack.children.length > 2) rack.lastElementChild.remove()
    const ok = $('button', row), text = $('small', row)
    ok.onclick = () => { ok.hidden = true; later(row, () => { text.textContent = 'Allowed'; row.classList.add('yes') }, () => { ok.hidden = false; ok.focus({ preventScroll: true }) }) }
  }
  get.click()
}

// ---- statistics
if ($('.stats')) {
  const box = $('.stats'), chart = $('.chart', box), kinds = $$('[data-k]', box), ranges = $$('[data-r]', box)
  const HOUR = [[4, 0, 0, 0, 0, 0, 6, 18, 12, 5, 8, 14, 22, 16, 6, 4, 9, 15, 21, 26, 12, 4, 0, 0], [1, 0, 0, 0, 0, 0, 2, 5, 4, 2, 3, 4, 6, 4, 2, 2, 3, 4, 5, 6, 3, 1, 0, 0], [0, 0, 0, 0, 0, 0, 0, 2, 1, 0, 0, 1, 2, 0, 0, 0, 1, 2, 3, 6, 4, 2, 0, 0]]
  const WEEK = [[251, 232, 244, 218, 205, 226, 202], [71, 66, 69, 60, 58, 61, 57], [38, 41, 33, 30, 27, 29, 24]], wob = [0, 9, -5, 12, 3, -8, 6, -3, 10, -6]
  const MONTH = [[290, 200, 4], [84, 56, 1], [61, 24, 1]].map(([a, b, k]) => Array.from({ length: 30 }, (_, i) => Math.round(a + (b - a) * i / 29 + wob[i % 10] * k * .5)))
  const DATA = [HOUR, WEEK, MONTH], DAYS = ['Wed', 'Thu', 'Fri', 'Sat', 'Sun', 'Mon', 'Tue']; let k = 2, r = 0
  const say = v => k === 0 ? (v >= 60 ? `${Math.floor(v / 60)} h ${Math.round(v % 60)} min` : `${Math.round(v)} min`) : String(Math.round(v))
  const name = i => r === 0 ? `${two(i)}:00` : r === 1 ? DAYS[i] : i === 29 ? 'today' : `${29 - i} days ago`
  function draw() {
    const all = DATA[r].map(d => d.reduce((a, b) => a + b, 0)), old = $$('button', chart)
    kinds.forEach((b, i) => { b.setAttribute('aria-pressed', i === k); const was = k; k = i; $('b', b).textContent = say(r ? all[i] / DATA[r][i].length : all[i]) + (r ? ' a day' : ''); k = was })
    ranges.forEach((b, i) => b.setAttribute('aria-pressed', i === r))
    const d = DATA[r][k], top = Math.max(...d)
    if (old.length !== d.length) { chart.replaceChildren(...d.map(() => { const b = document.createElement('button'); b.type = 'button'; b.append(document.createElement('i')); return b })); chart.offsetWidth }
    chart.style.setProperty('--gap', r === 1 ? '10px' : '4px')
    $$('button', chart).forEach((b, i) => { b.style.setProperty('--v', d[i] / top); b.setAttribute('aria-label', `${name(i)}: ${say(d[i])}`); b.classList.remove('sel'); b.onclick = () => { $('.sel', chart)?.classList.remove('sel'); b.classList.add('sel'); $('.hint', box).textContent = `${name(i)[0].toUpperCase() + name(i).slice(1)}: ${say(d[i])}` } })
    $('.hint', box).textContent = 'Example numbers. Tap a bar.'
  }
  kinds.forEach((b, i) => { b.onclick = () => { k = i; draw() } }); ranges.forEach((b, i) => { b.onclick = () => { r = i; draw() } }); draw()
}

// Every question has its own link: it opens that question, and opening one puts its link in the address bar.
const linked = () => { const q = document.getElementById(location.hash.slice(1)); if (q?.matches('details')) { q.open = true; q.scrollIntoView() } }
document.querySelectorAll('details[id]').forEach(q => q.addEventListener('toggle', () => {
  if (q.open) history.replaceState(null, '', '#' + q.id)
  else if (location.hash === '#' + q.id) history.replaceState(null, '', location.pathname + location.search)
}))
addEventListener('hashchange', linked); linked()
