import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import './App.css'

type Screen = 'register' | 'otp' | 'login' | 'home'
type Me = { fullName: string; mobile: string }
type Business = { id: string; name: string; status: string }

async function api(path: string, body?: object, method = body ? 'POST' : 'GET') {
  const res = await fetch(`/v1/auth/${path}`, {
    method,
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  })
  if (!res.ok) throw res.status
  const text = await res.text()
  return text ? JSON.parse(text) : null
}

const params = new URLSearchParams(window.location.search)
const owner = params.get('role') === 'owner'
const who = owner ? 'Business owner' : 'Customer'
const category = params.get('category')
const ownerPage = `/business?category=${encodeURIComponent(category ?? '')}`
const firstScreen: Screen = owner && params.get('mode') !== 'login' ? 'register' : 'login'

export default function App() {
  const [screen, setScreen] = useState<Screen>(firstScreen)
  const [me, setMe] = useState<Me | null>(null)
  const [userId, setUserId] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [loggingIn, setLoggingIn] = useState(false)
  const [businesses, setBusinesses] = useState<Business[]>([])

  useEffect(() => {
    api('me').then(showHome).catch(() => {})
  }, [])

  async function showHome(user: Me) {
    if (owner && category) return window.location.replace(ownerPage)
    if (owner) {
      const res = await fetch('/v1/businesses/mine')
      if (res.ok) setBusinesses(await res.json())
    }
    setMe(user)
    setScreen('home')
  }

  function go(next: Screen, note = '') {
    setScreen(next)
    setMessage(note)
  }

  async function run(action: () => Promise<void>, errors: Record<number, string>) {
    setBusy(true)
    setMessage('')
    try {
      await action()
    } catch (status) {
      setMessage(errors[status as number] ?? 'Something went wrong. Check that the backend is running.')
    } finally {
      setBusy(false)
    }
  }

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data = Object.fromEntries(new FormData(e.currentTarget)) as Record<string, string>

    if (screen === 'register') {
      if (data.password !== data.confirmPassword) return setMessage('The passwords do not match.')
      run(async () => {
        const result = await api('register', data)
        setUserId(result.userId)
        setLoggingIn(false)
        go('otp')
      }, {
        400: 'Check your name, mobile number and password.',
        409: 'This mobile number is already registered. Log in instead.',
      })
    } else if (screen === 'otp') {
      run(async () => {
        if (loggingIn) {
          await api('login/verify', { userId, code: data.code })
          await showHome(await api('me'))
        } else {
          await api('verify-otp', { userId, code: data.code })
          go('login', 'Mobile verified. You can log in now.')
        }
      }, { 400: 'That code is wrong or has expired. Try again or resend it.' })
    } else {
      run(async () => {
        const result = await api('login', data)
        setUserId(result.userId)
        setLoggingIn(true)
        go('otp')
      }, {
        401: 'Wrong mobile number or password.',
        403: 'This mobile number is not verified yet.',
      })
    }
  }

  const resend = () =>
    run(async () => {
      await api('resend-otp', { userId })
      setMessage('A new code was sent.')
    }, { 429: 'Wait a minute before asking for another code.' })

  const logout = () =>
    run(async () => {
      await api('logout', undefined, 'POST')
      setMe(null)
      go('login')
    }, {})

  const titles = { register: `${who} sign up`, otp: 'Verify your mobile', login: `${who} log in`, home: `Hello, ${me?.fullName}` }

  return (
    <main className="card">
      <h1>{titles[screen]}</h1>
      {message && <p className="message" role="status">{message}</p>}

      {screen === 'home' ? (
        <>
          <p>Signed in with {me?.mobile}</p>
          {owner && (
            <>
              <ul>
                {businesses.map((b) => (
                  <li key={b.id}>{b.name}: {b.status === 'PUBLISHED' ? 'published' : 'waiting for verification'}</li>
                ))}
              </ul>
              <p><a href="/business">Register a business</a></p>
            </>
          )}
          <p><a href="/">Back to start</a></p>
          <button onClick={logout} disabled={busy}>Log out</button>
        </>
      ) : (
        <form key={screen} onSubmit={submit}>
          {screen === 'register' && (
            <label>Full name<input name="fullName" required maxLength={150} autoComplete="name" /></label>
          )}
          {screen === 'otp' ? (
            <label>6-digit code<input name="code" required pattern="\d{6}" inputMode="numeric" autoComplete="one-time-code" /></label>
          ) : (
            <>
              <label>Mobile number<input name="mobile" required pattern="[6-9]\d{9}" inputMode="numeric" autoComplete="tel-national" /></label>
              <label>Password<input name="password" type="password" required minLength={screen === 'register' ? 8 : undefined} maxLength={64}
                autoComplete={screen === 'register' ? 'new-password' : 'current-password'} /></label>
            </>
          )}
          {screen === 'register' && (
            <label>Confirm password<input name="confirmPassword" type="password" required autoComplete="new-password" /></label>
          )}
          <button disabled={busy}>
            {screen === 'register' ? 'Create account' : screen === 'otp' ? 'Verify' : 'Log in'}
          </button>
        </form>
      )}

      {screen === 'login' && <button className="link" onClick={() => go('register')}>New here? Create an account</button>}
      {screen === 'register' && <button className="link" onClick={() => go('login')}>Have an account? Log in</button>}
      {screen === 'otp' && <button className="link" onClick={resend} disabled={busy}>Resend code</button>}
    </main>
  )
}