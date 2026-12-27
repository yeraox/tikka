import { MESSAGES, type Lang, type MessageKey } from '../i18n/messages'

/** The text for an API error code (ProblemDetail.code), in the given language. */
export function errorMessage(code: string | undefined, lang: Lang): string {
  const key = `code.${code}` as MessageKey
  return MESSAGES[lang][key] ?? MESSAGES[lang]['code.GENERIC']
}
