import { setupServer } from 'msw/node'

/** Every test starts with no handlers: each one declares the API answers it relies on. */
export const server = setupServer()
