import { useState } from 'react'
import type { FormEvent } from 'react'
import './App.css'
import './FormPreview.css'

export default function OwnerProfile({ onSaved }: { onSaved: () => void }) {
  const [message, setMessage] = useState('')

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    // Empty optional boxes are sent as null
    const body = Object.fromEntries(
      [...new FormData(e.currentTarget)].map(([key, value]) => [key, value === '' ? null : value]))
    try {
      const res = await fetch('/v1/me/profile', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      })
      if (res.ok) onSaved()
      else setMessage('Could not save. Check your details and try again.')
    } catch {
      setMessage('Could not reach the server.')
    }
  }

  return (
    <main className="card">
      <h1>Personal information</h1>
      {message && <p className="message" role="alert">{message}</p>}
      <form onSubmit={submit}>
        <label>Title
          <select name="title" required>
            <option value="">Choose one</option>
            {['Mr.', 'Ms.', 'Mrs.', 'Dr.', 'Prof.'].map((t) => <option key={t}>{t}</option>)}
          </select>
        </label>
        <label>First name<input name="firstName" required maxLength={60} /></label>
        <label>Middle name (optional)<input name="middleName" maxLength={60} /></label>
        <label>Last name<input name="lastName" required maxLength={60} /></label>
        <label>Email<input name="email" type="email" required maxLength={255} /></label>
        <label>Date of birth (optional)<input name="dateOfBirth" type="date" /></label>
        <label>Gender (optional)
          <select name="gender">
            <option value="">Prefer not to say</option>
            {['Female', 'Male', 'Other'].map((g) => <option key={g}>{g}</option>)}
          </select>
        </label>
        <button>Save and continue</button>
      </form>
    </main>
  )
}