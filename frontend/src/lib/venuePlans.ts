import type { Category, VenueType } from '../api/types'

/**
 * Plan templates of the venues, seen from above. The venues are predefined, so the shape of each section lives
 * here and not in the database (docs/fases/fase-10.md, "Plano del recinto"). Sections are matched to zones by
 * name; a venue whose zones do not match its template gets a generic plan.
 */

export type Point = [number, number]

export interface Section {
  /** Zone name this section draws. */
  name: string
  /** Number of the section ("101"), when it is one of many in a ring. */
  code?: string
  points: Point[]
  label: Point
  /** Where its rows look: straight to its inner edge, as the seats of a real stand do. */
  look: Point
  /** The part of the section to fill when that share of it (0 to 1) is free. */
  level: (share: number) => Point[]
}

export interface Decor {
  /** The stage, a football pitch, the round floor in the middle of an arena, or the bars of a festival. */
  kind: 'stage' | 'pitch' | 'ring' | 'bars'
  /** Left, top, width and height. */
  box: [number, number, number, number]
  /** Outline, when it is not the box itself. */
  points?: Point[]
}

export interface Plan {
  kind: VenueType | 'generic'
  width: number
  height: number
  sections: Section[]
  decor: Decor[]
}

/** A ring around the centre: a superellipse of semi-axes a and b. n = 2 is an ellipse; the higher, the squarer. */
interface Ring { cx: number; cy: number; a: number; b: number; n: number }

const HALF_PI = Math.PI / 2

function ringPoint({ cx, cy, a, b, n }: Ring, angle: number, depth: number): Point {
  const c = Math.cos(angle)
  const s = Math.sin(angle)
  const r = (Math.abs(c / (a + depth)) ** n + Math.abs(s / (b + depth)) ** n) ** (-1 / n)
  return [cx + r * c, cy + r * s]
}

function band(ring: Ring, from: number, to: number, inner: number, outer: number): Point[] {
  const steps = Math.max(10, Math.ceil((to - from) * 16))
  const angles = Array.from({ length: steps + 1 }, (_, i) => from + ((to - from) * i) / steps)
  return [...angles.map((t) => ringPoint(ring, t, outer)), ...angles.toReversed().map((t) => ringPoint(ring, t, inner))]
}

/** Straight ahead from the rows that run along the inner edge of a band. */
function lookOf(ring: Ring, from: number, to: number, inner: number, outer: number): Point {
  const [a, b] = [ringPoint(ring, from, inner), ringPoint(ring, to, inner)]
  const [near, far] = [ringPoint(ring, (from + to) / 2, inner), ringPoint(ring, (from + to) / 2, outer)]
  const across: Point = [a[1] - b[1], b[0] - a[0]]
  const inwards = across[0] * (near[0] - far[0]) + across[1] * (near[1] - far[1]) > 0 ? 1 : -1
  return [across[0] * inwards, across[1] * inwards]
}

function bandSection(ring: Ring, name: string, from: number, to: number, inner: number, outer: number, code?: string): Section {
  return {
    name,
    code,
    points: band(ring, from, to, inner, outer),
    label: ringPoint(ring, (from + to) / 2, (inner + outer) / 2),
    look: lookOf(ring, from, to, inner, outer),
    level: (share) => band(ring, from, to, inner, inner + (outer - inner) * share),
  }
}

/** A stand: `count` numbered sections of the same length along the ring, clockwise; the whole ring from the top by default. */
function ringSections(ring: Ring, name: string, first: number, count: number, inner: number, outer: number,
  from = -HALF_PI, to = 3 * HALF_PI): Section[] {
  const steps = 1440
  const lengths = [0]
  let previous = ringPoint(ring, from, (inner + outer) / 2)
  for (let i = 1; i <= steps; i++) {
    const next = ringPoint(ring, from + ((to - from) * i) / steps, (inner + outer) / 2)
    lengths.push(lengths[i - 1] + Math.hypot(next[0] - previous[0], next[1] - previous[1]))
    previous = next
  }
  const total = lengths[steps]
  const angleAt = (length: number) => from + ((to - from) * Math.max(0, lengths.findIndex((l) => l >= length))) / steps
  const gap = 1.6
  return Array.from({ length: count }, (_, i) => {
    const code = String(first + i)
    return bandSection(ring, `${name} ${code}`, angleAt((total * i) / count + gap), angleAt((total * (i + 1)) / count - gap), inner, outer, code)
  })
}

/** A floor to stand on: a rectangle with its two bottom corners rounded, filled from the bottom up. */
function floor(name: string, x1: number, y1: number, x2: number, y2: number, radius: number): Section {
  const shape = (top: number): Point[] => {
    const r = Math.min(radius, y2 - top)
    const corner = (cx: number, from: number) => Array.from({ length: 7 }, (_, i): Point => {
      const angle = from + (HALF_PI * i) / 6
      return [cx + r * Math.cos(angle), y2 - r + r * Math.sin(angle)]
    })
    return [[x1, top], [x2, top], ...corner(x2 - r, 0), ...corner(x1 + r, HALF_PI)]
  }
  return { name, points: shape(y1), label: [(x1 + x2) / 2, (y1 + y2) / 2], look: [0, -1], level: (share) => shape(y2 - (y2 - y1) * share) }
}

/** In a match the floor is the pitch: nobody stands on it (VenueRules in the backend). */
export const sellsTheFloor = (type: VenueType | undefined, category: Category | undefined) =>
  !(category === 'SPORT' && (type === 'STADIUM' || type === 'ARENA'))

/** A match has the pitch in the middle; anything else, a stage at one end and the floor in front. */
function stadium(names: string[], category?: Category): Plan {
  const bowl: Ring = { cx: 195, cy: 212, a: 82, b: 116, n: 2.7 }
  const concert = category ? category !== 'SPORT' : names.includes('Césped')
  return {
    kind: 'STADIUM', width: 390, height: 424,
    decor: concert ? [{ kind: 'stage', box: [143, 114, 104, 30] }] : [{ kind: 'pitch', box: [137, 122, 116, 180] }],
    sections: [
      ...(concert ? [floor('Césped', 138, 152, 252, 306, 14)] : []),
      ...ringSections(bowl, 'Grada Baja', 101, 12, 0, 44),
      ...ringSections(bowl, 'Grada Alta', 201, 16, 49, 94),
    ],
  }
}

function arena(_names: string[], category?: Category): Plan {
  const bowl: Ring = { cx: 195, cy: 190, a: 88, b: 126, n: 4 }
  const [start, end] = [-0.27 * Math.PI, 1.27 * Math.PI]
  return {
    kind: 'ARENA', width: 390, height: 416,
    decor: category === 'SPORT' ? [{ kind: 'pitch', box: [135, 98, 120, 196] }] : [{ kind: 'stage', box: [120, 46, 150, 34] }],
    sections: [
      ...(category === 'SPORT' ? [] : [floor('Pista', 119, 92, 271, 304, 36)]),
      ...ringSections(bowl, 'Grada Baja', 101, 13, 0, 44, start, end),
      ...ringSections(bowl, 'Grada Alta', 201, 17, 49, 94, start, end),
    ],
  }
}

function roundArena(): Plan {
  const bowl: Ring = { cx: 195, cy: 195, a: 72, b: 72, n: 2 }
  return {
    kind: 'ROUND_ARENA', width: 390, height: 390,
    decor: [{ kind: 'ring', box: [133, 133, 124, 124] }],
    sections: [...ringSections(bowl, 'Grada Baja', 1, 12, 0, 50), ...ringSections(bowl, 'Grada Alta', 13, 18, 55, 108)],
  }
}

function theatre(): Plan {
  const fan: Ring = { cx: 195, cy: -60, a: 150, b: 150, n: 2 }
  // Numbered from left to right as the audience sees the stage: against the clock.
  const rows = (name: string, first: number, count: number, half: number, inner: number, outer: number) => {
    const sections = ringSections(fan, name, first, count, inner, outer, HALF_PI - half, HALF_PI + half)
    const names = sections.map(({ name: own, code }) => ({ name: own, code }))
    return sections.map((section, i) => ({ ...section, ...names[count - 1 - i] }))
  }
  return {
    kind: 'THEATRE', width: 390, height: 380,
    decor: [{ kind: 'stage', box: [100, 22, 190, 36] }],
    sections: [
      ...rows('Platea Delantera', 1, 3, 0.62, 0, 68), ...rows('Platea Trasera', 4, 5, 0.6, 74, 142),
      ...rows('Anfiteatro', 9, 6, 0.51, 164, 212), ...rows('Galería', 15, 7, 0.445, 230, 276),
    ],
  }
}

function club(): Plan {
  const room: Ring = { cx: 195, cy: 176, a: 112, b: 142, n: 4.5 }
  return {
    kind: 'CLUB', width: 390, height: 388,
    decor: [{ kind: 'stage', box: [110, 26, 170, 38] }],
    sections: [
      floor('Pista', 89, 78, 301, 308, 52),
      ...ringSections(room, 'Balcón', 1, 11, 8, 54, -0.2 * Math.PI, 1.2 * Math.PI),
    ],
  }
}

function festival(): Plan {
  const field: Ring = { cx: 195, cy: -10, a: 80, b: 80, n: 2 }
  const degrees = (d: number) => HALF_PI + (d * Math.PI) / 180
  const area = (name: string, from: number, to: number, inner: number, outer: number) =>
    bandSection(field, name, degrees(from), degrees(to), inner, outer)
  const bars = band(field, degrees(21.2), degrees(30.5), 85, 290)
  return {
    kind: 'FESTIVAL', width: 390, height: 370,
    decor: [{ kind: 'stage', box: [100, 12, 190, 38] }, { kind: 'bars', box: [34, 160, 80, 180], points: bars }],
    sections: [area('VIP', -36, 36, 8, 76), area('General', -12.5, 20, 85, 290), area('Familias', -30.5, -13.7, 85, 290)],
  }
}

/** Stacked blocks under a stage, for venues without a template. */
function generic(names: string[]): Plan {
  const height = 84 + Math.max(1, names.length) * 66
  return {
    kind: 'generic', width: 390, height,
    decor: [{ kind: 'stage', box: [100, 20, 190, 38] }],
    sections: names.map((name, i) => {
      const inset = 30 + Math.min(i * 12, 60)
      return floor(name, inset, 76 + i * 66, 390 - inset, 134 + i * 66, 10)
    }),
  }
}

const TEMPLATES: Record<VenueType, (names: string[], category?: Category) => Plan> = {
  STADIUM: stadium, ARENA: arena, ROUND_ARENA: roundArena, THEATRE: theatre, CLUB: club, FESTIVAL: festival,
}

/** A quarter turn: the stadium is upright on phones, so its sections are big enough to tap, and lies down on wide screens. */
function lying(plan: Plan): Plan {
  const turned = ([x, y]: Point): Point => [y, plan.width - x]
  return {
    ...plan,
    width: plan.height,
    height: plan.width,
    decor: plan.decor.map(({ kind, box: [x, y, w, h] }) => ({ kind, box: [y, plan.width - x - w, h, w] })),
    sections: plan.sections.map((s) => ({
      ...s, points: s.points.map(turned), label: turned(s.label), look: [s.look[1], -s.look[0]], level: (share) => s.level(share).map(turned),
    })),
  }
}

export function planFor(type: VenueType | undefined, zoneNames: string[], narrow: boolean, category?: Category): Plan {
  const template = type ? TEMPLATES[type](zoneNames, category) : null
  const fits = template && zoneNames.every((name) => template.sections.some((s) => s.name === name))
  const plan = fits ? template : generic(zoneNames)
  return !narrow && plan.kind === 'STADIUM' ? lying(plan) : plan
}

/** What people look at: the stage, the pitch or the floor in the middle. */
export type Facing = 'stage' | 'pitch' | 'floor'

export function facingOf(plan: Plan): Facing {
  const kinds = plan.decor.map((d) => d.kind)
  return kinds.includes('pitch') ? 'pitch' : kinds.includes('ring') ? 'floor' : 'stage'
}

const degreesOf = ([x, y]: Point) => (Math.atan2(x, -y) * 180) / Math.PI

/**
 * How much the rows of a section turn to be as in the venue, in degrees clockwise: 0 looks up on the plan, 90 to the
 * right. In steps of 15, so that the rows stay readable.
 */
export function turnOf(plan: Plan, sectionName: string): number {
  const section = plan.sections.find((s) => s.name === sectionName)
  return section ? Math.round(degreesOf(section.look) / 15) * 15 || 0 : 0
}

/** Where the stage is for who sits in a section: 0 straight ahead, -1 all to the left, 1 all to the right. */
export function stageSideOf(plan: Plan, sectionName: string): number {
  const section = plan.sections.find((s) => s.name === sectionName)
  const target = plan.decor.find((d) => d.kind !== 'bars')
  if (!section || !target) return 0
  const [x, y, w, h] = target.box
  const angle = degreesOf([x + w / 2 - section.label[0], y + h / 2 - section.label[1]]) - degreesOf(section.look)
  const aside = ((angle + 540) % 360) - 180
  return Math.abs(aside) >= 90 ? Math.sign(aside) : Math.sin((aside * Math.PI) / 180)
}

/** Where the button of a section goes, in percent of the plan box, and the clip-path that gives it its shape. */
export function hitArea(plan: Plan, points: Point[]) {
  const xs = points.map(([x]) => x)
  const ys = points.map(([, y]) => y)
  const [x0, y0] = [Math.min(...xs), Math.min(...ys)]
  const [w, h] = [Math.max(...xs) - x0, Math.max(...ys) - y0]
  return {
    left: (x0 / plan.width) * 100,
    top: (y0 / plan.height) * 100,
    width: (w / plan.width) * 100,
    height: (h / plan.height) * 100,
    clipPath: `polygon(${points.map(([x, y]) => `${(((x - x0) / w) * 100).toFixed(2)}% ${(((y - y0) / h) * 100).toFixed(2)}%`).join(', ')})`,
  }
}
