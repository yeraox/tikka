/** Stands in for the browser's EventSource: the test says what the server sends. */
export class FakeStream {
  static last: FakeStream | undefined
  static opened = 0
  static CONNECTING = 0
  static OPEN = 1
  static CLOSED = 2
  readyState = 1
  onerror: (() => void) | undefined
  private readonly listeners = new Map<string, ((message: unknown) => void)[]>()

  constructor(url: string) {
    if (!url.includes('/api/events/')) return
    FakeStream.last = this
    FakeStream.opened++
  }

  addEventListener(type: string, listener: (message: unknown) => void) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), listener])
  }

  /** Outside act on purpose: two messages can arrive before the page draws again. */
  say(type: string, data: unknown = {}) {
    this.listeners.get(type)?.forEach((listener) => listener({ data: JSON.stringify(data) }))
  }

  /** The browser gives up: a 429 or 503 closes an EventSource for good. */
  refuse() {
    this.readyState = 2
    this.onerror?.()
  }

  close() { this.readyState = 2 }
}
