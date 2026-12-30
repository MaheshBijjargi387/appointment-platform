import { useEffect, useState } from 'react'
import './App.css'
import './Booking.css'
import { FieldInput, visibleKeys } from './FormPreview.tsx'
import type { Form, Value } from './FormPreview.tsx'

type Business = {
  category_id: string
  name: string
  slug: string
  short_description: string | null
  address: string
  area: string | null
  city: string
  state: string
  country: string
  category: string
}
type DirectoryBusiness = Omit<Business, 'category_id'>
type Service = {
  id: string
  name: string
  description: string | null
  duration_minutes: number
  buffer_minutes: number
  price_minor: number
  currency: string
  delivery_mode: string
}
type Slot = {
  resourceId: string
  resourceName: string
  startTime: string
  endTime: string
  startsAt: string
  priceMinor: number
  currency: string
  timeZone: string
}
type BookingResult = { id: string; status: string; startsAt: string; holdExpiresAt: string | null }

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
  return await response.json() as T
}

function localDateOffset(days: number) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const offset = date.getTimezoneOffset() * 60000
  return new Date(date.getTime() - offset).toISOString().slice(0, 10)
}

function formatPrice(minor: number, currency: string) {
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency,
    maximumFractionDigits: 2,
  }).format(minor / 100)
}

function messageFor(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 401) return 'Log in to confirm this appointment.'
    if (error.status === 404) return 'This business or service is no longer available.'
    if (error.status === 409) return 'That time was just taken. Choose another available time.'
    if (error.status === 400) return 'Complete the required booking form fields and try again.'
    if (error.status >= 500) return 'The server had a problem. Please try again.'
    return `The request could not be completed (HTTP ${error.status}).`
  }
  if (error instanceof TypeError) return 'Could not connect to the server. Check that it is running.'
  return 'Something went wrong. Please try again.'
}

function Brand() {
  return (
    <a className="brand" href="/" aria-label="Appointly home">
      <span className="brand-mark" aria-hidden="true">a</span>
      appointly
    </a>
  )
}

export default function Booking() {
  const slug = window.location.pathname.split('/').filter(Boolean)[1]
  const [directory, setDirectory] = useState<DirectoryBusiness[]>([])
  const [business, setBusiness] = useState<Business | null>(null)
  const [services, setServices] = useState<Service[]>([])
  const [serviceId, setServiceId] = useState('')
  const [date, setDate] = useState(localDateOffset(1))
  const [slots, setSlots] = useState<Slot[]>([])
  const [loading, setLoading] = useState(true)
  const [booking, setBooking] = useState(false)
  const [message, setMessage] = useState('')
  const [confirmation, setConfirmation] = useState<BookingResult | null>(null)
  const [form, setForm] = useState<Form | null>(null)
  const [answers, setAnswers] = useState<Record<string, Value>>({})
  const [query, setQuery] = useState('')
  const [category, setCategory] = useState('')
  const [city, setCity] = useState('')

  useEffect(() => {
    if (!slug) {
      const params = new URLSearchParams({ query, category, city })
      request<DirectoryBusiness[]>(`/v1/public/businesses?${params}`)
        .then(setDirectory)
        .catch((error: unknown) => setMessage(messageFor(error)))
        .finally(() => setLoading(false))
      return
    }

    Promise.all([
      request<Business>(`/v1/public/businesses/${encodeURIComponent(slug)}`),
      request<Service[]>(`/v1/public/businesses/${encodeURIComponent(slug)}/services`),
    ])
      .then(([profile, serviceRows]) => {
        setBusiness(profile)
        setServices(serviceRows)
        setServiceId(serviceRows[0]?.id ?? '')
        setAnswers({})
        return request<Form>(
          `/v1/public/categories/${encodeURIComponent(profile.category_id)}/forms/APPOINTMENT`,
        )
          .then(setForm)
          .catch((error: unknown) => {
            if (error instanceof ApiError && error.status === 404) {
              setForm(null)
              return
            }
            throw error
          })
      })
      .catch((error: unknown) => setMessage(messageFor(error)))
      .finally(() => setLoading(false))
  }, [slug, query, category, city])

  useEffect(() => {
    if (!slug || !serviceId || !date) return
    request<Slot[]>(
      `/v1/public/businesses/${encodeURIComponent(slug)}/availability/slots?serviceId=${encodeURIComponent(serviceId)}&date=${encodeURIComponent(date)}`,
    )
      .then(setSlots)
      .catch((error: unknown) => {
        setSlots([])
        setMessage(messageFor(error))
      })
  }, [slug, serviceId, date])

  async function book(slot: Slot) {
    if (!slug) return
    setBooking(true)
    setMessage('')
    try {
      const result = await request<BookingResult>(
        `/v1/public/businesses/${encodeURIComponent(slug)}/appointments`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            serviceId,
            resourceId: slot.resourceId,
            date,
            startTime: slot.startTime,
            answers,
          }),
        },
      )
      setConfirmation(result)
      setSlots((current) => current.filter((candidate) =>
        candidate.resourceId !== slot.resourceId || candidate.startTime !== slot.startTime))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        const next = `${window.location.pathname}?serviceId=${encodeURIComponent(serviceId)}&date=${encodeURIComponent(date)}`
        window.location.assign(`/account?role=client&next=${encodeURIComponent(next)}`)
        return
      }
      setMessage(messageFor(error))
    } finally {
      setBooking(false)
    }
  }

  const selectedService = services.find((service) => service.id === serviceId)
  const visibleAnswers = form ? visibleKeys(form, answers) : new Set<string>()
  const hasUnsupportedUploads = Boolean(form?.sections.some((section) =>
    section.fields.some((field) => visibleAnswers.has(field.key) && (field.type === 'FILE' || field.type === 'IMAGE'))))
  const hasMissingRequiredAnswers = Boolean(form?.sections.some((section) =>
    section.fields.some((field) => {
      if (!field.required || !visibleAnswers.has(field.key)) return false
      const value = answers[field.key]
      return value === undefined || value === '' || value === false || (Array.isArray(value) && value.length === 0)
    })))

  function chooseService(id: string) {
    setServiceId(id)
    setSlots([])
    setConfirmation(null)
    setMessage('')
  }

  function chooseDate(value: string) {
    setDate(value)
    setSlots([])
    setConfirmation(null)
    setMessage('')
  }

  return (
    <main className="booking-page">
      <header className="booking-header">
        <Brand />
        <nav><a href="/book">Browse businesses</a><a href="/account?role=client">Log in</a></nav>
      </header>

      {!slug ? (
        <>
          <section className="booking-intro">
            <p className="eyebrow">Find your next appointment</p>
            <h1>Good service starts with a good fit.</h1>
            <p>Explore published professionals and find a time that works for you.</p>
          </section>
          {message && <p className="booking-alert" role="status">{message}</p>}
          {loading ? <p className="booking-note">Finding available businesses…</p> : (
            <>
              <section className="directory-filters" aria-label="Filter businesses">
                <label>Search<input value={query} onChange={(event) => { setLoading(true); setQuery(event.target.value) }} placeholder="Name or service" /></label>
                <label>Category<input value={category} onChange={(event) => { setLoading(true); setCategory(event.target.value) }} placeholder="Any category" /></label>
                <label>City<input value={city} onChange={(event) => { setLoading(true); setCity(event.target.value) }} placeholder="Any city" /></label>
              </section>
              {directory.length ? (
                <section className="business-directory" aria-label="Available businesses">
                  {directory.map((item) => (
                    <a className="directory-card" href={`/book/${encodeURIComponent(item.slug)}`} key={item.slug}>
                      <span className="directory-mark" aria-hidden="true">{item.name.slice(0, 1)}</span>
                      <span className="directory-copy">
                        <small>{item.category}</small>
                        <strong>{item.name}</strong>
                        <span>{[item.area, item.city, item.state].filter(Boolean).join(', ')}</span>
                        <span>{item.short_description || item.address}</span>
                      </span>
                      <span className="directory-arrow" aria-hidden="true">→</span>
                    </a>
                  ))}
                </section>
              ) : <p className="booking-note">No businesses match those filters.</p>}
            </>
          )}
        </>
      ) : (
        <>
          {loading ? <p className="booking-note">Loading business details…</p> : business && (
            <>
              <section className="business-hero">
                <a className="back-link" href="/book">← All businesses</a>
                <p className="eyebrow">{business.category}</p>
                <h1>{business.name}</h1>
                <p>{business.short_description || business.address}</p>
                <small>{[business.area, business.city, business.state, business.country].filter(Boolean).join(' · ')}</small>
              </section>

              {message && <p className="booking-alert" role="status">{message}</p>}
              {confirmation && (
                <section className="booking-confirmation" role="status">
                  <span aria-hidden="true">✓</span>
                  <div>
                    <strong>{confirmation.status === 'CONFIRMED' ? 'Your appointment is confirmed' : 'Your request is on its way'}</strong>
                    <p>{new Date(confirmation.startsAt).toLocaleString([], { dateStyle: 'full', timeStyle: 'short' })}</p>
                    {confirmation.holdExpiresAt && <small>The business will confirm before {new Date(confirmation.holdExpiresAt).toLocaleString()}.</small>}
                  </div>
                </section>
              )}

              <section className="booking-workspace">
                <div className="booking-selection">
                  <div className="booking-section-heading">
                    <span>01</span><div><h2>Choose a service</h2><p>Select what you would like to book.</p></div>
                  </div>
                  {services.length ? (
                    <div className="service-options">
                      {services.map((service) => (
                        <label className={`public-service ${serviceId === service.id ? 'selected' : ''}`} key={service.id}>
                          <input
                            type="radio"
                            name="service"
                            value={service.id}
                            checked={serviceId === service.id}
                            onChange={() => chooseService(service.id)}
                          />
                          <span className="public-service-content">
                            <strong>{service.name}</strong>
                            <small>{service.duration_minutes} min · {service.delivery_mode.replaceAll('_', ' ').toLowerCase()}</small>
                            {service.description && <span>{service.description}</span>}
                          </span>
                          <strong className="public-service-price">{formatPrice(service.price_minor, service.currency)}</strong>
                        </label>
                      ))}
                    </div>
                  ) : <p className="booking-note">This business has not added any bookable services yet.</p>}
                  {form && (
                    <section className="booking-intake">
                      <div className="booking-section-heading">
                        <span>02</span><div><h2>Before your visit</h2><p>Share a few details with the business.</p></div>
                      </div>
                      {form.sections.map((section) => (
                        <section key={section.title}>
                          <h3>{section.title}</h3>
                          {section.fields.filter((field) =>
                            visibleAnswers.has(field.key) && field.type !== 'FILE' && field.type !== 'IMAGE').map((field) => (
                            <FieldInput
                              key={field.key}
                              field={field}
                              value={answers[field.key]}
                              onChange={(value) => setAnswers((current) => ({ ...current, [field.key]: value }))}
                            />
                          ))}
                        </section>
                      ))}
                      {hasUnsupportedUploads && (
                        <p className="booking-alert" role="status">
                          This form asks for a file or image. Online booking is unavailable until upload support is enabled.
                        </p>
                      )}
                      {hasMissingRequiredAnswers && <p className="booking-note">Complete the required form fields to continue.</p>}
                    </section>
                  )}
                </div>

                <div className="booking-availability">
                  <div className="booking-section-heading">
                    <span>03</span><div><h2>Pick a time</h2><p>Times are shown in the business’s local timezone.</p></div>
                  </div>
                  <label className="date-picker">Appointment date
                    <input type="date" value={date} min={localDateOffset(0)} onChange={(event) => chooseDate(event.target.value)} />
                  </label>
                  {selectedService && <p className="slot-price">{formatPrice(selectedService.price_minor, selectedService.currency)} <span>· {selectedService.duration_minutes} minutes</span></p>}
                  {slots.length ? (
                    <div className="slot-grid">
                      {slots.map((slot) => (
                        <button
                          className="slot-button"
                          key={`${slot.resourceId}-${slot.startTime}`}
                          disabled={booking || hasUnsupportedUploads || hasMissingRequiredAnswers}
                          onClick={() => void book(slot)}
                        >
                          <strong>{slot.startTime.slice(0, 5)}</strong>
                          {slot.resourceName !== 'Business' && <small>{slot.resourceName}</small>}
                        </button>
                      ))}
                    </div>
                  ) : (
                    <p className="booking-note">
                      {serviceId && !message ? 'No times are available for this date. Try another day.' : 'Choose a service to see available times.'}
                    </p>
                  )}
                </div>
              </section>
            </>
          )}
          {!loading && !business && <p className="booking-note">This business could not be found.</p>}
        </>
      )}
      <footer className="booking-footer"><Brand /><span>Thoughtful scheduling for the work you do.</span></footer>
    </main>
  )
}
