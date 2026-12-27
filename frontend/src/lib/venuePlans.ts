import type { VenueType } from '../api/types'

/**
 * Plan templates of the venues. The venues are predefined, so the shape of each section lives here and not in
 * the database (docs/fases/fase-10.md, "Plano del recinto"). Sections are matched to zones by name; a venue
 * whose zones do not match its template gets a generic plan.
 */

export type Point = [number, number]

export interface Section {
  /** Zone name this section draws. */
  name: string
  points: Point[]
  label: Point
}

export interface Decor {
  kind: 'stage' | 'pitch'
  points: Point[]
  label: Point
}

export interface Plan {
  width: number
  height: number
  sections: Section[]
  decor: Decor[]
}

const rect = (x1: number, y1: number, x2: number, y2: number): Point[] => [[x1, y1], [x2, y1], [x2, y2], [x1, y2]]

/** A band of a ring between two radii, from angle a1 to a2 (degrees, 0 = right, 90 = down). */
function arcBand(cx: number, cy: number, r1: number, r2: number, a1: number, a2: number, steps = 18): Point[] {
  const at = (r: number, a: number): Point => [cx + r * Math.cos((a * Math.PI) / 180), cy + r * Math.sin((a * Math.PI) / 180)]
  const outer: Point[] = []
  const inner: Point[] = []
  for (let i = 0; i <= steps; i++) {
    const a = a1 + ((a2 - a1) * i) / steps
    outer.push(at(r2, a))
    inner.unshift(at(r1, a))
  }
  return [...outer, ...inner]
}

function stadium(): Plan {
  return {
    width: 160,
    height: 100,
    decor: [{ kind: 'pitch', points: rect(46, 30, 114, 70), label: [80, 50] }],
    sections: [
      { name: 'Césped', points: rect(48, 32, 112, 68), label: [80, 50] },
      { name: 'Tribuna Baja', points: [[45, 74], [115, 74], [126, 85], [34, 85]], label: [80, 79.5] },
      { name: 'Tribuna Alta', points: [[33, 87], [127, 87], [137, 98], [23, 98]], label: [80, 92.5] },
      { name: 'Preferencia Baja', points: [[34, 15], [126, 15], [115, 26], [45, 26]], label: [80, 20.5] },
      { name: 'Preferencia Alta', points: [[23, 2], [137, 2], [127, 13], [33, 13]], label: [80, 7.5] },
      { name: 'Fondo Norte', points: [[41, 29], [41, 71], [9, 84], [9, 16]], label: [24, 50] },
      { name: 'Fondo Sur', points: [[119, 29], [151, 16], [151, 84], [119, 71]], label: [136, 50] },
    ],
  }
}

function arena(): Plan {
  return {
    width: 160,
    height: 110,
    decor: [{ kind: 'stage', points: rect(50, 4, 110, 14), label: [80, 9] }],
    sections: [
      { name: 'Pista', points: rect(46, 20, 114, 78), label: [80, 49] },
      { name: 'Lateral Oeste', points: [[4, 10], [40, 18], [40, 82], [4, 94]], label: [22, 52] },
      { name: 'Lateral Este', points: [[120, 18], [156, 10], [156, 94], [120, 82]], label: [138, 52] },
      { name: 'Fondo', points: [[44, 86], [116, 86], [136, 106], [24, 106]], label: [80, 96] },
    ],
  }
}

function theatre(): Plan {
  return {
    width: 140,
    height: 116,
    decor: [{ kind: 'stage', points: rect(35, 2, 105, 12), label: [70, 7] }],
    sections: [
      { name: 'Platea', points: arcBand(70, 4, 16, 52, 28, 152), label: [70, 38] },
      { name: 'Anfiteatro', points: arcBand(70, 4, 56, 84, 28, 152), label: [70, 74] },
      { name: 'Palcos', points: arcBand(70, 4, 88, 104, 40, 140), label: [70, 101] },
    ],
  }
}

function club(): Plan {
  return {
    width: 120,
    height: 90,
    decor: [{ kind: 'stage', points: rect(30, 4, 90, 14), label: [60, 9] }],
    sections: [{ name: 'Pista', points: rect(14, 22, 106, 84), label: [60, 53] }],
  }
}

/** Stacked blocks under a stage, for venues without a template. */
function generic(names: string[]): Plan {
  const rows = Math.max(1, names.length)
  const height = 20 + rows * 22
  return {
    width: 120,
    height,
    decor: [{ kind: 'stage', points: rect(30, 4, 90, 14), label: [60, 9] }],
    sections: names.map((name, i) => {
      const y = 20 + i * 22
      const inset = Math.min(i * 4, 20)
      return { name, points: rect(10 + inset, y, 110 - inset, y + 18), label: [60, y + 9] }
    }),
  }
}

const TEMPLATES: Record<VenueType, () => Plan> = { STADIUM: stadium, ARENA: arena, THEATRE: theatre, CLUB: club }

/** Swaps the axes: the stadium goes upright on phones so its sections are big enough to tap. */
function upright(plan: Plan): Plan {
  const swap = ([x, y]: Point): Point => [y, x]
  return {
    width: plan.height,
    height: plan.width,
    decor: plan.decor.map((d) => ({ ...d, points: d.points.map(swap), label: swap(d.label) })),
    sections: plan.sections.map((s) => ({ ...s, points: s.points.map(swap), label: swap(s.label) })),
  }
}

export function planFor(type: VenueType | undefined, zoneNames: string[], narrow: boolean): Plan {
  const template = type ? TEMPLATES[type]() : null
  const fits = template && zoneNames.every((name) => template.sections.some((s) => s.name === name))
  const plan = fits ? template : generic(zoneNames)
  return narrow && type === 'STADIUM' && fits ? upright(plan) : plan
}

/** CSS clip-path for a section, in percent of the plan box. */
export function clipPath(plan: Plan, points: Point[]): string {
  return `polygon(${points.map(([x, y]) => `${((x / plan.width) * 100).toFixed(2)}% ${((y / plan.height) * 100).toFixed(2)}%`).join(', ')})`
}
