import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { FieldInput, visibleKeys } from './FormPreview.tsx'
import type { Form, Value } from './FormPreview.tsx'
import './App.css'
import './Start.css'
import './FormPreview.css'
import OwnerProfile from './OwnerProfile.tsx'

type Category = { id: string; name: string; parentId: string | null; icon: string | null }

export default function BusinessRegister() {
  const [signedIn, setSignedIn] = useState<boolean | null>(null)
  const [categories, setCategories] = useState<Category[]>([])
  const [categoryId, setCategoryId] = useState(
    () => new URLSearchParams(window.location.search).get('category') ?? '')
  const [form, setForm] = useState<Form | null>(null)
  const [values, setValues] = useState<Record<string, Value>>({})
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState('')
  const [hasProfile, setHasProfile] = useState<boolean | null>(null)
  const [parent, setParent] = useState<Category | null>(null)

  useEffect(() => {
    fetch('/v1/auth/me').then((res) => setSignedIn(res.ok)).catch(() => setSignedIn(false))
    fetch('/v1/me/profile')
      .then((res) => (res.ok ? res.json() : null))
      .then((profile) => { if (profile) setHasProfile(Boolean(profile.firstName)) })
      .catch(() => {})
    fetch('/v1/public/categories')
      .then((res) => (res.ok ? res.json() : Promise.reject()))
      .then(setCategories)
      .catch(() => setMessage('Could not load categories. Check that the backend is running.'))
    if (categoryId) choose(categoryId)
  }, [])

  async function choose(id: string) {
    setCategoryId(id)
    setForm(null)
    setValues({})
    setMessage('')
    if (!id) return
    const res = await fetch(`/v1/public/categories/${id}/forms/REGISTRATION`)
    if (res.ok) setForm(await res.json())
    else if (res.status !== 404) setMessage('Could not load the form. Choose the category again.')
  }

  const visible = form ? visibleKeys(form, values) : new Set<string>()

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data = new FormData(e.currentTarget)
    // get() returns the first match, so these always read the business boxes
    const text = (key: string) => (data.get(key) as string | null)?.trim() || null
    const answers = Object.fromEntries(Object.entries(values).filter(([key]) => visible.has(key)))
    // Only the business details are taken from FormData; category answers come from state
    const [name, description, phone, address, city] = ['name', 'description', 'phone', 'address', 'city'].map(text)
    const details = {
      ...Object.fromEntries(['designation', 'shortDescription', 'website', 'businessEmail', 'experienceYears',
        'languages', 'country', 'state', 'area', 'pinCode', 'mapsLink'].map((key) => [key, text(key)])),
      onlineService: data.has('onlineService'),
      homeVisit: data.has('homeVisit'),
    }
    setBusy(true)
    setMessage('')
    try {
      const res = await fetch('/v1/businesses', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ categoryId, name, description, phone, address, city, answers, details }),
      })
      if (res.ok) {
        const result = await res.json()
        setDone(result.status === 'PUBLISHED'
          ? 'Your business is published.'
          : 'Your business is saved and waiting for verification.')
      } else if (res.status === 401) setSignedIn(false)
      else setMessage('Could not save. Check the details and try again.')
    } catch {
      setMessage('Could not reach the server.')
    } finally {
      setBusy(false)
    }
  }

  if (signedIn === null) return <main className="card">Loading</main>
  if (done) return <main className="card"><h1>{done}</h1></main>

  if (!categoryId) {
    const shown = categories.filter((c) => c.parentId === (parent?.id ?? null))
    return (
      <main className="card">
        <h1>{parent ? parent.name : 'What type of business?'}</h1>
        {message && <p className="message" role="alert">{message}</p>}
        <div className="tiles">
          {shown.map((c) => (
            <button type="button" className="tile" key={c.id}
              onClick={() => (categories.some((x) => x.parentId === c.id) ? setParent(c) : choose(c.id))}>
              {c.icon && <span>{c.icon}</span>}
              {c.name}
            </button>
          ))}
        </div>
        {parent && <button className="link" onClick={() => setParent(null)}>Back</button>}
      </main>
    )
  }

  if (!signedIn) {
    return (
      <main className="card">
        <h1>Next, your owner account</h1>
        <div className="tiles">
          <a className="tile" href={`/account?role=owner&category=${categoryId}`}>Sign up or log in</a>
          <button type="button" className="tile" onClick={() => choose('')}>Change business type</button>
        </div>
      </main>
    )
  }

  if (hasProfile === false) return <OwnerProfile onSaved={() => setHasProfile(true)} />

  return (
    <main className="card">
      <h1>Register your business</h1>
      <button className="link" onClick={() => choose('')}>
        {categories.find((c) => c.id === categoryId)?.name} (change)
      </button>
      {message && <p className="message" role="alert">{message}</p>}
      <form onSubmit={submit}>
        <label>Business / clinic / office name<input name="name" required maxLength={150} /></label>
        <label>Professional designation (optional)<input name="designation" maxLength={100} /></label>
        <label>Short description (optional)<input name="shortDescription" maxLength={200} /></label>
        <label>Detailed description (optional)<textarea name="description" rows={3} maxLength={2000} /></label>
        <label>Website (optional)<input name="website" type="url" placeholder="https://" maxLength={255} /></label>
        <label>Business email (optional)<input name="businessEmail" type="email" maxLength={255} /></label>
        <label>Contact number<input name="phone" required pattern="[6-9]\d{9}" inputMode="numeric" /></label>
        <label>Years of experience (optional)<input name="experienceYears" type="number" min={0} max={80} /></label>
        <label>Languages spoken (optional)<input name="languages" placeholder="English, Hindi" maxLength={200} /></label>

        <h2>Location</h2>
        <label>Country<input name="country" required defaultValue="India" maxLength={60} /></label>
        <label>State<input name="state" required maxLength={100} /></label>
        <label>City<input name="city" required maxLength={100} /></label>
        <label>Area (optional)<input name="area" maxLength={100} /></label>
        <label>Full address<input name="address" required maxLength={300} /></label>
        <label>PIN code<input name="pinCode" required pattern="[1-9]\d{5}" inputMode="numeric" /></label>
        <label>Google Maps link (optional)<input name="mapsLink" type="url" pattern="https://.+" maxLength={500} /></label>
        <label className="choice"><input name="onlineService" type="checkbox" />Online service available</label>
        <label className="choice"><input name="homeVisit" type="checkbox" />Home visit available</label>

        {form?.sections.map((section) => (
          <section key={section.title}>
            <h2>{section.title}</h2>
            {section.fields.filter((f) => visible.has(f.key)).map((field) => (
              <FieldInput key={`${categoryId}-${field.key}`} field={field} value={values[field.key]}
                onChange={(v) => setValues((old) => ({ ...old, [field.key]: v }))} />
            ))}
          </section>
        ))}
        <button disabled={busy}>Register business</button>
      </form>
    </main>
  )
}