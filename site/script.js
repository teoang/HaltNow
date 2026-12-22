// Small touches only: the page is complete without this file.
document.documentElement.classList.add('js')
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches

if (!calm) {
  // Things come up once, when they are first seen.
  document.querySelectorAll('.bars span').forEach((b, i) => b.style.setProperty('--i', i))
  document.querySelectorAll('.steps .see, .tiles article, .install li').forEach(e => e.classList.add('rise'))
  const seen = new IntersectionObserver(list => list.forEach(({ isIntersecting, target }) => {
    if (!isIntersecting) return
    seen.unobserve(target)
    target.classList.add('in')
    const n = target.matches('[data-drain]') && target.querySelector('[data-from]')
    if (n) count(n, +n.dataset.from, +n.textContent)
  }), { threshold: .25 })
  document.querySelectorAll('.rise, [data-drain]').forEach(e => seen.observe(e))

  // The ring's minutes go down with it.
  function count(e, from, to) {
    const start = performance.now()
    const step = now => {
      const t = Math.min((now - start) / 2600, 1)
      e.textContent = Math.round(from + (to - from) * (1 - (1 - t) ** 3))
      if (t < 1) requestAnimationFrame(step)
    }
    requestAnimationFrame(step)
  }

  // One evening: the line draws itself with the scroll, and the clock follows.
  const steps = document.querySelector('.steps')
  const ink = steps.querySelector('.ink')
  const clock = steps.querySelector('.clock')
  const stops = [...steps.querySelectorAll('article')].map(a => ({ a, min: a.querySelector('time').textContent.split(':').reduce((h, m) => h * 60 + +m, 0) }))
  let waiting = false
  function draw() {
    waiting = false
    const box = steps.getBoundingClientRect()
    const mid = innerHeight / 2
    if (box.top > innerHeight || box.bottom < 0) return
    ink.style.setProperty('--done', Math.min(Math.max((mid - box.top) / box.height, 0), 1) * 100 + '%')
    const at = stops.map(s => { const r = s.a.getBoundingClientRect(); return r.top + r.height / 2 })
    let m = stops[0].min
    for (let i = 0; i < at.length; i++) {
      if (at[i] <= mid) m = stops[i].min
      else { if (i) m += Math.floor((stops[i].min - stops[i - 1].min) * (mid - at[i - 1]) / (at[i] - at[i - 1])); break }
    }
    clock.textContent = Math.floor(m / 60) + ':' + String(m % 60).padStart(2, '0')
  }
  const ask = () => { if (!waiting) { waiting = true; requestAnimationFrame(draw) } }
  addEventListener('scroll', ask, { passive: true })
  addEventListener('resize', ask)
  draw()

  // The mascots follow the pointer; on a phone, the scroll.
  const eyes = [...document.querySelectorAll('.look .m')]
  const look = (x, y) => eyes.forEach(e => {
    const r = e.getBoundingClientRect()
    if (r.bottom < 0 || r.top > innerHeight) return
    const dx = x - (r.left + r.width / 2), dy = y - (r.top + r.height * .45), d = Math.max(Math.hypot(dx, dy), 160)
    e.style.setProperty('--lx', (dx / d).toFixed(2))
    e.style.setProperty('--ly', (dy / d).toFixed(2))
  })
  if (matchMedia('(hover: hover)').matches) addEventListener('pointermove', e => look(e.clientX, e.clientY), { passive: true })
  else addEventListener('scroll', () => look(innerWidth / 2, innerHeight * .35), { passive: true })
}
