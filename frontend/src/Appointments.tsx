import { useEffect, useState } from 'react'
import './App.css'
import './Appointments.css'

type CustomerAppointment = {
  id: string
  status: string
  starts_at: string
  ends_at: string
  price_minor: number
  business_name: string
  business_slug: string
  service_name: string
}

type Business = { id: string; name: string; status: string }
type BusinessAppointment = {
  id: string
  status: string
  starts_at: string
  ends_at: string
  hold_expires_at: string | null
  price_minor: number
  customer_name: string
  customer_mobile: string
  service_name: string
  resource_name: string
  intake_answers: Record<string, unknown>
}

class ApiError extends Error {
  readonly status: number

  constructor(status: number) {
    super(`Request failed with HTTP ${status}`)
    this.status = status
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, init)
  if (!response.ok) throw new ApiError(response.status)
  return response.status === 204 ? undefined as T : await response.json() as T
}

function errorMessage(error: unknown) {
  if (error instanceof ApiError && error.status === 401) return 'Log in to manage appointments.'
  if (error instanceof ApiError && error.status === 404) return 'This item is no longer available.'
  if (error instanceof ApiError && error.status === 409) return 'This appointment has already changed. Refresh and try again.'
  if (error instanceof ApiError && error.status >= 500) return 'The server had a problem. Please try again.'
  if (error instanceof ApiError) return `The request could not be completed (HTTP ${error.status}).`
  if (error instanceof TypeError) return 'Could not connect to the server. Check that it is running.'
  return 'Something went wrong. Please try again.'
}

function formatTime(value: string) {
  return new Date(value).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' })
}

function Brand() {
  return <a className="brand" href="/" aria-label="Appointly home"><span className="brand-mark" aria-hidden="true">a</span>appointly</a>
}

export function CustomerAppointments() {
  const [appointments, setAppointments] = useState<CustomerAppointment[]>([])
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState('')
  const [message, setMessage] = useState('')

  useEffect(() => {
    let active = true
    request<CustomerAppointment[]>('/v1/appointments/mine')
      .then((rows) => { if (active) setAppointments(rows) })
      .catch((error: unknown) => { if (active) setMessage(errorMessage(error)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [])

  async function cancel(id: string) {
    setBusy(id)
    setLoading(true)
    setMessage('')
    try {
      await request(`/v1/appointments/${id}/cancel`, { method: 'POST' })
      setAppointments(await request<CustomerAppointment[]>('/v1/appointments/mine'))
      setMessage('Appointment cancelled.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy('')
    }
  }

  return (
    <main className="appointments-page">
      <header className="appointments-header"><Brand /><nav><a href="/book">Find a business</a><a href="/account?role=client">Account</a></nav></header>
      <section className="appointments-title">
        <p className="eyebrow">Your schedule</p><h1>Your appointments</h1>
        <p>Review upcoming visits and keep track of past appointments.</p>
      </section>
      {message && <p className="appointments-message" role="status">{message}</p>}
      {loading ? <p className="appointments-empty">Loading appointments…</p> : appointments.length ? (
        <section className="appointment-list" aria-label="Your appointments">
          {appointments.map((appointment) => (
            <article className="appointment-card" key={appointment.id}>
              <div className="appointment-card-heading">
                <div><p className="eyebrow">{appointment.business_name}</p><h2>{appointment.service_name}</h2></div>
                <span className={`appointment-status status-${appointment.status.toLowerCase()}`}>{appointment.status.toLowerCase().replaceAll('_', ' ')}</span>
              </div>
              <p>{formatTime(appointment.starts_at)}</p>
              <a href={`/book/${encodeURIComponent(appointment.business_slug)}`}>Business details</a>
              {['PENDING', 'CONFIRMED'].includes(appointment.status) && (
                <button className="small-action" disabled={busy === appointment.id} onClick={() => void cancel(appointment.id)}>
                  {busy === appointment.id ? 'Cancelling…' : 'Cancel appointment'}
                </button>
              )}
            </article>
          ))}
        </section>
      ) : <p className="appointments-empty">You don’t have any appointments yet. <a href="/book">Explore businesses</a>.</p>}
      <footer className="appointments-footer"><Brand /><span>Thoughtful scheduling for the work you do.</span></footer>
    </main>
  )
}

export function BusinessAppointments() {
  const [businesses, setBusinesses] = useState<Business[]>([])
  const [businessId, setBusinessId] = useState('')
  const [appointments, setAppointments] = useState<BusinessAppointment[]>([])
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState('')
  const [message, setMessage] = useState('')

  useEffect(() => {
    request<Business[]>('/v1/businesses/mine')
      .then((rows) => {
        setBusinesses(rows)
        if (rows[0]) setBusinessId(rows[0].id)
        else setLoading(false)
      })
      .catch((error: unknown) => {
        setMessage(errorMessage(error))
        setLoading(false)
      })
  }, [])

  useEffect(() => {
    if (!businessId) return
    request<BusinessAppointment[]>(`/v1/businesses/${businessId}/appointments`)
      .then(setAppointments)
      .catch((error: unknown) => setMessage(errorMessage(error)))
      .finally(() => setLoading(false))
  }, [businessId])

  async function updateStatus(appointmentId: string, status: string) {
    setBusy(appointmentId)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/appointments/${appointmentId}`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status }),
      })
      const rows = await request<BusinessAppointment[]>(`/v1/businesses/${businessId}/appointments`)
      setAppointments(rows)
      setMessage(`Appointment ${status.toLowerCase()}.`)
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy('')
    }
  }

  return (
    <main className="appointments-page">
      <header className="appointments-header"><Brand /><nav><a href="/manage">Services & availability</a><a href="/account?role=owner">Account</a></nav></header>
      <section className="appointments-title appointments-business-title">
        <div><p className="eyebrow">Business workspace</p><h1>Appointments</h1><p>Review requests and keep your schedule up to date.</p></div>
        {businesses.length > 1 && (
          <label className="appointment-business-picker">Business
            <select value={businessId} onChange={(event) => { setLoading(true); setBusinessId(event.target.value) }}>
              {businesses.map((business) => <option key={business.id} value={business.id}>{business.name}</option>)}
            </select>
          </label>
        )}
      </section>
      {message && <p className="appointments-message" role="status">{message}</p>}
      {!loading && !businesses.length ? (
        <p className="appointments-empty">Register a business before managing its appointments. <a href="/business">Register a business</a>.</p>
      ) : loading ? <p className="appointments-empty">Loading appointments…</p> : appointments.length ? (
        <section className="appointment-list" aria-label="Business appointments">
          {appointments.map((appointment) => (
            <article className="appointment-card" key={appointment.id}>
              <div className="appointment-card-heading">
                <div><p className="eyebrow">{appointment.customer_name} · {appointment.customer_mobile}</p><h2>{appointment.service_name}</h2></div>
                <span className={`appointment-status status-${appointment.status.toLowerCase()}`}>{appointment.status.toLowerCase().replaceAll('_', ' ')}</span>
              </div>
              <p>{formatTime(appointment.starts_at)} · {appointment.resource_name}</p>
              {Object.keys(appointment.intake_answers ?? {}).length > 0 && (
                <details className="appointment-intake">
                  <summary>Customer intake answers</summary>
                  <dl>{Object.entries(appointment.intake_answers).map(([key, value]) => (
                    <div key={key}><dt>{key.replaceAll('_', ' ')}</dt><dd>{Array.isArray(value) ? value.join(', ') : String(value)}</dd></div>
                  ))}</dl>
                </details>
              )}
              {appointment.hold_expires_at && appointment.status === 'PENDING' && <small>Request expires {formatTime(appointment.hold_expires_at)}</small>}
              <div className="appointment-actions">
                {appointment.status === 'PENDING' && <>
                  <button disabled={busy === appointment.id} onClick={() => void updateStatus(appointment.id, 'CONFIRMED')}>Confirm</button>
                  <button className="secondary-submit" disabled={busy === appointment.id} onClick={() => void updateStatus(appointment.id, 'REJECTED')}>Reject</button>
                </>}
                {appointment.status === 'CONFIRMED' && <>
                  <button disabled={busy === appointment.id} onClick={() => void updateStatus(appointment.id, 'COMPLETED')}>Mark completed</button>
                  <button className="secondary-submit" disabled={busy === appointment.id} onClick={() => void updateStatus(appointment.id, 'CANCELLED')}>Cancel</button>
                </>}
              </div>
            </article>
          ))}
        </section>
      ) : <p className="appointments-empty">No appointments yet. New booking requests will appear here.</p>}
      <footer className="appointments-footer"><Brand /><span>Thoughtful scheduling for the work you do.</span></footer>
    </main>
  )
}
