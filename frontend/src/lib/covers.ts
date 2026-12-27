import musica from '../assets/covers/01_musica.png'
import teatro from '../assets/covers/02_teatro-opera.png'
import danza from '../assets/covers/03_danza.png'
import deporte from '../assets/covers/04_deporte.png'
import otros from '../assets/covers/05_otros.png'

const COVERS: Record<string, string> = { MUSIC: musica, THEATRE: teatro, DANCE: danza, SPORT: deporte, OTHER: otros }

/** The illustration of an event's category; an event without one uses the general cover. */
export function coverFor(category: string | undefined): string {
  return (category && COVERS[category]) || otros
}
