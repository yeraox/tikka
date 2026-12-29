import { useEffect, useRef } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { useNotices } from '../app/NoticesProvider'
import { Loading } from '../components/StateMessage'

/**
 * Signs out once the page before has been left: a form with changes can still say no, and a private page does not
 * leave its address for the next person. Only from the menu: a link to here from elsewhere signs nobody out.
 */
export default function SignOutPage() {
  const { signOut } = useAuth()
  const { error } = useI18n()
  const { notify, clear } = useNotices()
  const navigate = useNavigate()
  const asked = (useLocation().state as { signOut?: boolean } | null)?.signOut === true
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    const leave = async () => {
      if (asked) {
        try {
          await signOut()
          clear()
        } catch (e) {
          notify({ tone: 'warning', title: error(e instanceof ApiError ? e.code : undefined) })
        }
      }
      await navigate('/', { replace: true })
    }
    void leave()
  }, [asked, signOut, clear, notify, error, navigate])

  return <Loading />
}
