/** What a buyer asked for before seeing the seats. It only recommends: the seats taken in the end are another matter. */
export interface PurchaseChoice {
  quantity: number
  /** Per ticket. */
  budget?: number
  accessible: boolean
}

/** Per person and event, for as long as the tab is open. */
const key = (accountId: number, eventId: string | number) => `tikka.choice.${accountId}.${eventId}`

export function rememberChoice(accountId: number, eventId: string | number, choice: PurchaseChoice) {
  try {
    sessionStorage.setItem(key(accountId, eventId), JSON.stringify(choice))
  } catch {
    // Not remembered: the address still carries it.
  }
}

export function rememberedChoice(accountId: number | undefined, eventId: string | number): PurchaseChoice | undefined {
  if (accountId === undefined) return undefined
  try {
    const stored = sessionStorage.getItem(key(accountId, eventId))
    return stored ? (JSON.parse(stored) as PurchaseChoice) : undefined
  } catch {
    return undefined
  }
}
