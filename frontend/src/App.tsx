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
    const next = params.get('next')
    if (!owner && next?.startsWith('/') && !next.startsWith('//')) return window.location.replace(next)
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
    } catch (error) {
      if (typeof error === 'number') {
        setMessage(errors[error] ?? (error >= 500
          ? 'The server encountered a problem. Please try again in a moment.'
          : `The request could not be completed (HTTP ${error}).`))
      } else if (error instanceof TypeError) {
        setMessage('Could not connect to the server. Check that the backend is running.')
      } else {
        setMessage('Something went wrong. Please try again.')
      }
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

  const titles = { register: 'Create your account', otp: 'Verify your mobile', login: 'Welcome back', home: `Hello, ${me?.fullName}` }
  const descriptions: Record<Screen, string> = {
    register: 'A few details to get you started. Your account works across the whole platform.',
    otp: 'Enter the six-digit code sent to your mobile number to continue securely.',
    login: `Sign in to your ${who.toLowerCase()} account to pick up where you left off.`,
    home: 'Your account is ready. Manage your profile and get started whenever you are.',
  }

  return (
    <main className="auth-layout">
      <section className="auth-panel">
        <a className="brand" href="/" aria-label="Open home">
          <span className="brand-mark" aria-hidden="true">a</span>
          appointly
        </a>
        <div className="auth-content">
          <p className="eyebrow">{screen === 'home' ? 'Your account' : `${who} · ${screen === 'otp' ? 'Secure verification' : 'Appointments, made simple'}`}</p>
          <h1>{titles[screen]}</h1>
          <p className="auth-intro">{descriptions[screen]}</p>
          {message && <p className="message" role="status">{message}</p>}

          {screen === 'home' ? (
            <div className="account-home">
              <p className="account-meta">Signed in with <strong>{me?.mobile}</strong></p>
              {owner && (
                <>
                  <h2>Your businesses</h2>
                  {businesses.length > 0 ? (
                    <ul className="business-list">
                      {businesses.map((business) => (
                        <li key={business.id}>
                          <strong>{business.name}</strong>
                          <span className="business-status">
                            {business.status === 'PUBLISHED' ? 'Published' : 'In review'}
                          </span>
                        </li>
                      ))}
                    </ul>
                  ) : <p className="account-meta">Your business listings will appear here once registered.</p>}
                </>
              )}
              <div className="account-actions">
                {owner && <a className="primary-button" href="/business">Register a business</a>}
                {owner && <a className="secondary-button" href="/business/edit">Edit business profile</a>}
                {owner && <a className="secondary-button" href="/manage/appointments">Manage appointments</a>}
                {owner && <a className="secondary-button" href="/manage">Manage services & availability</a>}
                {!owner && <a className="primary-button" href="/book">Explore appointments</a>}
                {!owner && <a className="secondary-button" href="/appointments">My appointments</a>}
                <a className="secondary-button" href="/">Back to home</a>
                <button className="secondary-button" onClick={logout} disabled={busy}>Log out</button>
              </div>
            </div>
          ) : (
            <>
              <form key={screen} onSubmit={submit}>
                {screen === 'register' && (
                  <label>Full name<input name="fullName" required maxLength={150} autoComplete="name" placeholder="Your name" /></label>
                )}
                {screen === 'otp' ? (
                  <label>6-digit code<input name="code" required pattern="\d{6}" inputMode="numeric" autoComplete="one-time-code" placeholder="000000" /></label>
                ) : (
                  <>
                    <label>Mobile number<input name="mobile" required pattern="[6-9]\d{9}" inputMode="numeric" autoComplete="tel-national" placeholder="10-digit mobile number" /></label>
                    <label>Password<input name="password" type="password" required minLength={screen === 'register' ? 8 : undefined} maxLength={64}
                      autoComplete={screen === 'register' ? 'new-password' : 'current-password'} placeholder={screen === 'register' ? 'At least 8 characters' : 'Your password'} /></label>
                  </>
                )}
                {screen === 'register' && (
                  <label>Confirm password<input name="confirmPassword" type="password" required autoComplete="new-password" placeholder="Enter your password again" /></label>
                )}
                <button disabled={busy}>
                  {busy ? 'Please wait…' : screen === 'register' ? 'Create account' : screen === 'otp' ? 'Verify and continue' : 'Log in'}
                </button>
              </form>

              {screen === 'login' && <button className="link" onClick={() => go('register')}>New here? Create an account</button>}
              {screen === 'register' && <button className="link" onClick={() => go('login')}>Have an account? Log in</button>}
              {screen === 'otp' && <button className="link" onClick={resend} disabled={busy}>Resend code</button>}
            </>
          )}
        </div>
        <small className="auth-footnote">Secure access for customers and service providers</small>
      </section>

      <aside className="auth-story" aria-label="Appointment scheduling preview">
        <span className="story-tag">One platform, many possibilities</span>
        <div className="story-illustration" aria-hidden="true">
          <div className="schedule-card">
            <div className="schedule-top"><div><span>Your schedule</span><strong>October 2026</strong></div><span>•••</span></div>
            <div className="calendar-days">
              {['M', 'T', 'W', 'T', 'F', 'S', 'S', '12', '13', '14', '15', '16', '17', '18'].map((day, index) => (
                <b className={day === '15' ? 'selected' : ''} key={`${day}-${index}`}>{day}</b>
              ))}
            </div>
            <div className="appointment-preview">
              <span className="appointment-dot" />
              <span><strong>A little time, well spent</strong><small>Your day, thoughtfully organized</small></span>
            </div>
          </div>
        </div>
        <h2>Make time for what matters.</h2>
        <p>Find trusted professionals or bring your services online with a simpler way to manage appointments.</p>
      </aside>
    </main>
  )
}