import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import './App.css'
import './Appointments.css'

type Business = { id: string; name: string; status: string }
type Profile = {
  id: string
  name: string
  description: string | null
  phone: string
  address: string
  city: string
  designation: string | null
  short_description: string | null
  website: string | null
  business_email: string | null
  experience_years: number | null
  languages: string | null
  country: string | null
  state: string | null
  area: string | null
  pin_code: string | null
  maps_link: string | null
  online_service: boolean
  home_visit: boolean
}

function errorMessage(status: number) {
  if (status === 401) return 'Log in again to edit your business.'
  if (status === 404) return 'This business could not be found.'
  if (status >= 500) return 'The server encountered a problem. Please try again.'
  return `The request could not be completed (HTTP ${status}). Check the submitted details.`
}

export default function BusinessProfile() {
  const [businesses, setBusinesses] = useState<Business[]>([])
  const [businessId, setBusinessId] = useState('')
  const [profile, setProfile] = useState<Profile | null>(null)
  const [profileBusinessId, setProfileBusinessId] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')

  useEffect(() => {
    fetch('/v1/businesses/mine')
      .then(async (response) => {
        if (!response.ok) throw response.status
        const rows = await response.json() as Business[]
        setBusinesses(rows)
        if (rows[0]) setBusinessId(rows[0].id)
        else setLoading(false)
      })
      .catch((error: unknown) => {
        setMessage(typeof error === 'number' ? errorMessage(error) : 'Could not connect to the server.')
        setLoading(false)
      })
  }, [])

  useEffect(() => {
    if (!businessId) {
      return
    }
    fetch(`/v1/businesses/${businessId}`)
      .then(async (response) => {
        if (!response.ok) throw response.status
        setProfile(await response.json() as Profile)
        setProfileBusinessId(businessId)
        setMessage('')
      })
      .catch((error: unknown) => setMessage(typeof error === 'number' ? errorMessage(error) : 'Could not connect to the server.'))
      .finally(() => setLoading(false))
  }, [businessId])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!profile) return
    const data = new FormData(event.currentTarget)
    const text = (key: string) => String(data.get(key) ?? '').trim() || null
    setBusy(true)
    setMessage('')
    try {
      const response = await fetch(`/v1/businesses/${businessId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: text('name'),
          description: text('description'),
          phone: text('phone'),
          address: text('address'),
          city: text('city'),
          details: {
            designation: text('designation'),
            shortDescription: text('shortDescription'),
            website: text('website'),
            businessEmail: text('businessEmail'),
            experienceYears: text('experienceYears') === null ? null : Number(text('experienceYears')),
            languages: text('languages'),
            country: text('country'),
            state: text('state'),
            area: text('area'),
            pinCode: text('pinCode'),
            mapsLink: text('mapsLink'),
            onlineService: data.has('onlineService'),
            homeVisit: data.has('homeVisit'),
          },
        }),
      })
      if (!response.ok) throw response.status
      const refreshed = await fetch(`/v1/businesses/${businessId}`)
      if (!refreshed.ok) throw refreshed.status
      setProfile(await refreshed.json() as Profile)
      setProfileBusinessId(businessId)
      setBusinesses((rows) => rows.map((business) =>
        business.id === businessId ? { ...business, name: String(data.get('name')) } : business))
      setMessage('Business profile saved.')
    } catch (error) {
      setMessage(typeof error === 'number' ? errorMessage(error) : 'Could not connect to the server.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="appointments-page">
      <header className="appointments-header"><a className="brand" href="/"><span className="brand-mark" aria-hidden="true">a</span>appointly</a><nav><a href="/manage/appointments">Appointments</a><a href="/manage">Services & availability</a></nav></header>
      <section className="appointments-title"><p className="eyebrow">Business workspace</p><h1>Edit business profile</h1><p>Keep your public business information accurate and up to date.</p></section>
      {message && <p className="appointments-message" role="status">{message}</p>}
      {businesses.length > 1 && <label className="appointment-business-picker">Business
        <select value={businessId} onChange={(event) => { setLoading(true); setBusinessId(event.target.value) }}>
          {businesses.map((business) => <option key={business.id} value={business.id}>{business.name}</option>)}
        </select>
      </label>}
      {!loading && !businesses.length ? <p className="appointments-empty">Register a business before editing its profile. <a href="/business">Register a business</a>.</p> : loading || !profile || profileBusinessId !== businessId ? <p className="appointments-empty">Loading business profile…</p> : (
        <form className="business-profile-form" key={businessId} onSubmit={save}>
          <label>Business name<input name="name" required maxLength={150} defaultValue={profile.name} /></label>
          <label>Professional designation<input name="designation" maxLength={100} defaultValue={profile.designation ?? ''} /></label>
          <label>Short description<input name="shortDescription" maxLength={200} defaultValue={profile.short_description ?? ''} /></label>
          <label>Detailed description<textarea name="description" rows={4} maxLength={2000} defaultValue={profile.description ?? ''} /></label>
          <div className="profile-form-row">
            <label>Contact number<input name="phone" required pattern="[6-9]\d{9}" inputMode="numeric" defaultValue={profile.phone} /></label>
            <label>Business email<input name="businessEmail" type="email" maxLength={255} defaultValue={profile.business_email ?? ''} /></label>
          </div>
          <label>Website<input name="website" type="url" maxLength={255} defaultValue={profile.website ?? ''} /></label>
          <div className="profile-form-row">
            <label>Years of experience<input name="experienceYears" type="number" min={0} max={80} defaultValue={profile.experience_years ?? ''} /></label>
            <label>Languages spoken<input name="languages" maxLength={200} defaultValue={profile.languages ?? ''} /></label>
          </div>
          <h2>Location</h2>
          <div className="profile-form-row">
            <label>Country<input name="country" required maxLength={60} defaultValue={profile.country ?? 'India'} /></label>
            <label>State<input name="state" required maxLength={100} defaultValue={profile.state ?? ''} /></label>
          </div>
          <div className="profile-form-row">
            <label>City<input name="city" required maxLength={100} defaultValue={profile.city} /></label>
            <label>Area<input name="area" maxLength={100} defaultValue={profile.area ?? ''} /></label>
          </div>
          <label>Full address<input name="address" required maxLength={300} defaultValue={profile.address} /></label>
          <div className="profile-form-row">
            <label>PIN code<input name="pinCode" required pattern="[1-9]\d{5}" inputMode="numeric" defaultValue={profile.pin_code ?? ''} /></label>
            <label>Google Maps link<input name="mapsLink" type="url" pattern="https://.+" maxLength={500} defaultValue={profile.maps_link ?? ''} /></label>
          </div>
          <label className="profile-choice"><input name="onlineService" type="checkbox" defaultChecked={profile.online_service} />Online service available</label>
          <label className="profile-choice"><input name="homeVisit" type="checkbox" defaultChecked={profile.home_visit} />Home visit available</label>
          <button disabled={busy}>{busy ? 'Saving…' : 'Save business profile'}</button>
        </form>
      )}
      <footer className="appointments-footer"><a className="brand" href="/"><span className="brand-mark" aria-hidden="true">a</span>appointly</a><span>Thoughtful scheduling for the work you do.</span></footer>
    </main>
  )
}
