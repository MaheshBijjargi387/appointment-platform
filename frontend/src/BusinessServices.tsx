import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import './App.css'
import './BusinessServices.css'

type Business = { id: string; name: string; status: string }
type Service = {
  id: string
  name: string
  description: string | null
  duration_minutes: number
  buffer_minutes: number
  price_minor: number
  delivery_mode: string
  confirmation_mode: string
  active: boolean
}
type Resource = { id: string; name: string; kind: string; capacity: number; active: boolean }
type WorkingHour = { weekday: number; opens_at: string; closes_at: string }
type ScheduleException = {
  id: string
  local_date: string
  starts_at: string
  ends_at: string
  kind: 'OPEN' | 'CLOSED'
  reason: string | null
}
type Policy = { advance_days: number; minimum_notice_minutes: number; hold_minutes: number }

const weekdays = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']

class RequestError extends Error {
  readonly status: number

  constructor(status: number) {
    super(`Request failed with HTTP ${status}`)
    this.status = status
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, init)
  if (!response.ok) throw new RequestError(response.status)
  if (response.status === 204) return undefined as T
  return await response.json() as T
}

function errorMessage(error: unknown) {
  if (error instanceof RequestError) {
    if (error.status === 401) return 'Your session has expired. Log in again to manage your business.'
    if (error.status === 404) return 'This business or item could not be found.'
    if (error.status >= 500) return 'The server encountered a problem. Please try again.'
    return `The request could not be completed (HTTP ${error.status}). Check the submitted details.`
  }
  if (error instanceof TypeError) return 'Could not connect to the server. Check that the backend is running.'
  return 'Something went wrong. Please try again.'
}

function payload(body: object): RequestInit {
  return { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }
}

export default function BusinessServices() {
  const [businesses, setBusinesses] = useState<Business[]>([])
  const [businessId, setBusinessId] = useState('')
  const [services, setServices] = useState<Service[]>([])
  const [resources, setResources] = useState<Resource[]>([])
  const [exceptions, setExceptions] = useState<ScheduleException[]>([])
  const [assignments, setAssignments] = useState<Record<string, string[]>>({})
  const [hours, setHours] = useState<Record<number, { enabled: boolean; opensAt: string; closesAt: string }>>(
    Object.fromEntries(weekdays.map((_, index) => [
      index + 1, { enabled: false, opensAt: '09:00', closesAt: '17:00' },
    ])),
  )
  const [policy, setPolicy] = useState<Policy>({ advance_days: 90, minimum_notice_minutes: 60, hold_minutes: 720 })
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')

  useEffect(() => {
    request<Business[]>('/v1/businesses/mine')
      .then((result) => {
        setBusinesses(result)
        if (result[0]) setBusinessId(result[0].id)
      })
      .catch((error: unknown) => setMessage(errorMessage(error)))
      .finally(() => setLoading(false))
  }, [])

  useEffect(() => {
    if (!businessId) return
    void loadBusiness(businessId)
  }, [businessId])

  async function loadBusiness(id: string) {
    setBusy(true)
    try {
      const [serviceRows, resourceRows, hourRows, exceptionRows, policyRow] = await Promise.all([
        request<Service[]>(`/v1/businesses/${id}/services`),
        request<Resource[]>(`/v1/businesses/${id}/resources`),
        request<WorkingHour[]>(`/v1/businesses/${id}/availability/working-hours`),
        request<ScheduleException[]>(`/v1/businesses/${id}/availability/exceptions`),
        request<Policy>(`/v1/businesses/${id}/availability/policy`),
      ])
      const serviceResources = await Promise.all(serviceRows.map((service) =>
        request<Resource[]>(`/v1/businesses/${id}/services/${service.id}/resources`)))
      setServices(serviceRows)
      setResources(resourceRows)
      setExceptions(exceptionRows)
      setAssignments(Object.fromEntries(serviceRows.map((service, index) => [
        service.id, serviceResources[index].map((resource) => resource.id),
      ])))
      setHours((current) => {
        const next = Object.fromEntries(weekdays.map((_, index) => [
          index + 1, { ...current[index + 1], enabled: false },
        ])) as typeof current
        for (const hour of hourRows) {
          next[hour.weekday] = {
            enabled: true,
            opensAt: hour.opens_at.slice(0, 5),
            closesAt: hour.closes_at.slice(0, 5),
          }
        }
        return next
      })
      setPolicy(policyRow)
      setMessage('')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function submitService(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!businessId) return
    const form = event.currentTarget
    const data = new FormData(form)
    const price = Number(data.get('price'))
    if (!Number.isFinite(price) || price < 0) {
      setMessage('Enter a valid non-negative service price.')
      return
    }
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/services`, payload({
        name: data.get('name'),
        description: data.get('description') || null,
        durationMinutes: Number(data.get('durationMinutes')),
        bufferMinutes: Number(data.get('bufferMinutes')),
        priceMinor: Math.round(price * 100),
        deliveryMode: data.get('deliveryMode'),
        confirmationMode: data.get('confirmationMode'),
      }))
      form.reset()
      await loadBusiness(businessId)
      setMessage('Service added.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function submitResource(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!businessId) return
    const form = event.currentTarget
    const data = new FormData(form)
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/resources`, payload({
        name: data.get('name'),
        kind: data.get('kind'),
        capacity: Number(data.get('capacity')),
      }))
      form.reset()
      await loadBusiness(businessId)
      setMessage('Bookable resource added.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function saveAssignments(serviceId: string) {
    const resourceIds = assignments[serviceId] ?? []
    if (resourceIds.length === 0) {
      setMessage('Assign at least one bookable resource to each service.')
      return
    }
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/services/${serviceId}/resources`, {
        ...payload({ resourceIds }), method: 'PUT',
      })
      setMessage('Service resources updated.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function toggleService(service: Service) {
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/services/${service.id}/active?active=${!service.active}`, {
        method: 'PATCH',
      })
      await loadBusiness(businessId)
      setMessage(service.active ? 'Service paused.' : 'Service is active.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function saveHours(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const schedule = weekdays.flatMap((_, index) => {
      const day = hours[index + 1]
      return day.enabled ? [{ weekday: index + 1, opensAt: day.opensAt, closesAt: day.closesAt }] : []
    })
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/availability/working-hours`, {
        ...payload({ hours: schedule }), method: 'PUT',
      })
        .then(() => undefined)
      await loadBusiness(businessId)
      setMessage('Weekly availability saved.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function savePolicy(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/availability/policy`, {
        ...payload({
          advanceDays: Number(data.get('advanceDays')),
          minimumNoticeMinutes: Number(data.get('minimumNoticeMinutes')),
          holdMinutes: Math.round(Number(data.get('holdHours')) * 60),
        }),
        method: 'PUT',
      })
      await loadBusiness(businessId)
      setMessage('Booking policies saved.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function addException(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/availability/exceptions`, payload({
        date: data.get('date'),
        startsAt: data.get('startsAt'),
        endsAt: data.get('endsAt'),
        kind: data.get('kind'),
        reason: data.get('reason') || null,
      }))
      form.reset()
      await loadBusiness(businessId)
      setMessage('Schedule exception added.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function deleteException(exceptionId: string) {
    setBusy(true)
    setMessage('')
    try {
      await request(`/v1/businesses/${businessId}/availability/exceptions/${exceptionId}`, { method: 'DELETE' })
      await loadBusiness(businessId)
      setMessage('Schedule exception removed.')
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  if (loading) return <main className="card">Loading business settings…</main>
  if (businesses.length === 0) {
    return (
      <main className="card manage-empty">
        <p className="eyebrow">Business setup</p>
        <h1>Set up your services</h1>
        {message && <p className="message" role="alert">{message}</p>}
        <p>Register a business first, then you can add bookable services and working hours.</p>
        <a className="primary-button" href="/business">Register your business</a>
      </main>
    )
  }

  return (
    <main className="manage-page">
      <header className="manage-header">
        <a className="brand" href="/">
          <span className="brand-mark" aria-hidden="true">a</span>
          appointly
        </a>
        <a className="text-link" href="/account?role=owner">← Owner account</a>
      </header>

      <div className="manage-title">
        <div>
          <p className="eyebrow">Business workspace</p>
          <h1>Services & availability</h1>
          <p>Choose what customers can book and when you’re open.</p>
        </div>
        <label className="business-picker">Business
          <select value={businessId} onChange={(event) => setBusinessId(event.target.value)}>
            {businesses.map((business) => (
              <option key={business.id} value={business.id}>{business.name} · {business.status.replace('_', ' ')}</option>
            ))}
          </select>
        </label>
      </div>

      {message && <p className="message manage-message" role="status">{message}</p>}

      <div className="manage-grid">
        <section className="manage-panel manage-services">
          <div className="panel-heading">
            <div><p className="eyebrow">Your catalogue</p><h2>Bookable services</h2></div>
            <span className="count-pill">{services.length}</span>
          </div>
          {services.length === 0 ? (
            <p className="empty-hint">No services yet. Add your first service below.</p>
          ) : (
            <ul className="service-list">
              {services.map((service) => (
                <li key={service.id} className={!service.active ? 'service-inactive' : ''}>
                  <div className="service-summary">
                    <div><strong>{service.name}</strong><small>{service.duration_minutes} min · {service.delivery_mode.replace('_', ' ').toLowerCase()}</small></div>
                    <div className="service-price">
                      <strong>{new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' })
                        .format(service.price_minor / 100)}</strong>
                      <button type="button" className="small-action" onClick={() => toggleService(service)} disabled={busy}>
                        {service.active ? 'Pause' : 'Activate'}
                      </button>
                    </div>
                  </div>
                  {service.description && <p className="service-description">{service.description}</p>}
                  <fieldset className="resource-assignments">
                    <legend>Available resources</legend>
                    {resources.map((resource) => (
                      <label className="inline-choice" key={resource.id}>
                        <input type="checkbox" checked={(assignments[service.id] ?? []).includes(resource.id)}
                          onChange={(event) => setAssignments((current) => ({
                            ...current,
                            [service.id]: event.target.checked
                              ? [...(current[service.id] ?? []), resource.id]
                              : (current[service.id] ?? []).filter((id) => id !== resource.id),
                          }))} />
                        {resource.name} <small>({resource.kind.toLowerCase()}, capacity {resource.capacity})</small>
                      </label>
                    ))}
                    <button type="button" className="small-action" onClick={() => saveAssignments(service.id)} disabled={busy}>
                      Save resource assignment
                    </button>
                  </fieldset>
                </li>
              ))}
            </ul>
          )}

          <form className="manage-form" onSubmit={submitService}>
            <h3>Add a service</h3>
            <label>Service name<input name="name" required maxLength={120} placeholder="e.g. Consultation" /></label>
            <label>Description (optional)<textarea name="description" maxLength={2000} rows={2} /></label>
            <div className="field-row">
              <label>Duration<input name="durationMinutes" type="number" min={5} max={480} defaultValue={30} required /></label>
              <label>Buffer after<input name="bufferMinutes" type="number" min={0} max={120} defaultValue={0} required /></label>
              <label>Price (INR)<input name="price" type="number" min={0} step="0.01" defaultValue={0} required /></label>
            </div>
            <div className="field-row">
              <label>Where
                <select name="deliveryMode" defaultValue="AT_BUSINESS">
                  <option value="AT_BUSINESS">At your business</option>
                  <option value="AT_CUSTOMER">At customer location</option>
                  <option value="ONLINE">Online</option>
                </select>
              </label>
              <label>Confirmation
                <select name="confirmationMode" defaultValue="MANUAL">
                  <option value="MANUAL">Approve requests</option>
                  <option value="AUTOMATIC">Confirm automatically</option>
                </select>
              </label>
            </div>
            <button disabled={busy}>{busy ? 'Saving…' : 'Add service'}</button>
          </form>
        </section>

        <section className="manage-panel">
          <div className="panel-heading">
            <div><p className="eyebrow">Weekly schedule</p><h2>Working hours</h2></div>
          </div>
          <form className="manage-form hours-form" onSubmit={saveHours}>
            {weekdays.map((day, index) => {
              const weekday = index + 1
              const value = hours[weekday]
              return (
                <div className="hours-row" key={day}>
                  <label className="day-toggle">
                    <input type="checkbox" checked={value.enabled}
                      onChange={(event) => setHours((current) => ({
                        ...current, [weekday]: { ...current[weekday], enabled: event.target.checked },
                      }))} />
                    <span>{day}</span>
                  </label>
                  {value.enabled ? (
                    <div className="hours-times">
                      <input aria-label={`${day} opening time`} type="time" value={value.opensAt}
                        onChange={(event) => setHours((current) => ({
                          ...current, [weekday]: { ...current[weekday], opensAt: event.target.value },
                        }))} />
                      <span>to</span>
                      <input aria-label={`${day} closing time`} type="time" value={value.closesAt}
                        onChange={(event) => setHours((current) => ({
                          ...current, [weekday]: { ...current[weekday], closesAt: event.target.value },
                        }))} />
                    </div>
                  ) : <span className="closed-label">Closed</span>}
                </div>
              )
            })}
            <button disabled={busy}>{busy ? 'Saving…' : 'Save weekly hours'}</button>
          </form>

          <form className="manage-form policy-form" key={businessId} onSubmit={savePolicy}>
            <h3>Booking policies</h3>
            <div className="field-row">
              <label>Book ahead (days)<input name="advanceDays" type="number" min={1} max={730} defaultValue={policy.advance_days} required /></label>
              <label>Minimum notice (minutes)<input name="minimumNoticeMinutes" type="number" min={0} max={10080} defaultValue={policy.minimum_notice_minutes} required /></label>
              <label>Pending hold (hours)<input name="holdHours" type="number" min={1 / 60} max={168} step="0.25" defaultValue={policy.hold_minutes / 60} required /></label>
            </div>
            <button className="secondary-submit" disabled={busy}>Save booking policies</button>
          </form>
        </section>

        <section className="manage-panel">
          <div className="panel-heading">
            <div><p className="eyebrow">Rooms, staff, equipment</p><h2>Bookable resources</h2></div>
          </div>
          {resources.length > 0 && (
            <ul className="resource-list">
              {resources.map((resource) => (
                <li key={resource.id}>
                  <strong>{resource.name}</strong>
                  <span>{resource.kind.toLowerCase()} · capacity {resource.capacity}</span>
                </li>
              ))}
            </ul>
          )}
          <form className="manage-form" onSubmit={submitResource}>
            <h3>Add a resource</h3>
            <label>Name<input name="name" required maxLength={120} placeholder="e.g. Room 2" /></label>
            <div className="field-row">
              <label>Type
                <select name="kind" defaultValue="ROOM">
                  <option value="STAFF">Staff member</option>
                  <option value="ROOM">Room</option>
                  <option value="EQUIPMENT">Equipment</option>
                  <option value="BUSINESS">Business</option>
                </select>
              </label>
              <label>Capacity<input name="capacity" type="number" min={1} max={100} defaultValue={1} required /></label>
            </div>
            <button className="secondary-submit" disabled={busy}>Add resource</button>
          </form>
        </section>

        <section className="manage-panel">
          <div className="panel-heading">
            <div><p className="eyebrow">One-off changes</p><h2>Schedule exceptions</h2></div>
          </div>
          {exceptions.length > 0 && (
            <ul className="exception-list">
              {exceptions.map((exception) => (
                <li key={exception.id}>
                  <span><strong>{exception.local_date}</strong> · {exception.starts_at.slice(0, 5)}–{exception.ends_at.slice(0, 5)} · {exception.kind.toLowerCase()}
                    {exception.reason && <small>{exception.reason}</small>}
                  </span>
                  <button className="small-action" type="button" onClick={() => deleteException(exception.id)} disabled={busy}>Remove</button>
                </li>
              ))}
            </ul>
          )}
          <form className="manage-form" onSubmit={addException}>
            <h3>Add a date override</h3>
            <div className="field-row">
              <label>Date<input name="date" type="date" required /></label>
              <label>Change
                <select name="kind" defaultValue="CLOSED">
                  <option value="CLOSED">Block time</option>
                  <option value="OPEN">Open extra time</option>
                </select>
              </label>
            </div>
            <div className="field-row">
              <label>From<input name="startsAt" type="time" defaultValue="09:00" required /></label>
              <label>Until<input name="endsAt" type="time" defaultValue="17:00" required /></label>
            </div>
            <label>Reason (optional)<input name="reason" maxLength={200} placeholder="Holiday, break, special hours…" /></label>
            <button className="secondary-submit" disabled={busy}>Add exception</button>
          </form>
        </section>
      </div>
    </main>
  )
}
