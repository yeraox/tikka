import { CATEGORIES, type Category } from '../api/types'
import music1 from '../assets/covers/01_musica.png'
import music2 from '../assets/covers/01_musica-2.svg'
import music3 from '../assets/covers/01_musica-3.svg'
import theatre1 from '../assets/covers/02_teatro-opera.png'
import theatre2 from '../assets/covers/02_teatro-opera-2.svg'
import theatre3 from '../assets/covers/02_teatro-opera-3.svg'
import dance1 from '../assets/covers/03_danza.png'
import dance2 from '../assets/covers/03_danza-2.svg'
import dance3 from '../assets/covers/03_danza-3.svg'
import sport1 from '../assets/covers/04_deporte.png'
import sport2 from '../assets/covers/04_deporte-2.svg'
import sport3 from '../assets/covers/04_deporte-3.svg'
import other1 from '../assets/covers/05_otros.png'
import other2 from '../assets/covers/05_otros-2.svg'
import other3 from '../assets/covers/05_otros-3.svg'

/** The gallery, by category. The API stores the code: "music-2" is the second one of music. */
const GALLERY: Record<Category, string[]> = {
  MUSIC: [music1, music2, music3],
  THEATRE: [theatre1, theatre2, theatre3],
  DANCE: [dance1, dance2, dance3],
  SPORT: [sport1, sport2, sport3],
  OTHER: [other1, other2, other3],
}

export const coversOf = (category: Category) =>
  GALLERY[category].map((image, i) => ({ code: `${category.toLowerCase()}-${i + 1}`, image, number: i + 1 }))

const BY_CODE = new Map(CATEGORIES.flatMap(coversOf).map(({ code, image }) => [code, image]))

/** The cover that was chosen or, without one, that of the category; an event without either uses the general one. */
export function coverFor(category: string | undefined, cover?: string | null): string {
  return (cover && BY_CODE.get(cover)) || (GALLERY[category as Category] ?? GALLERY.OTHER)[0]
}
