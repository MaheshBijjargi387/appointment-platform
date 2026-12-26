import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import './App.css'
import './FormPreview.css'

export type Value = string | boolean | string[]
type Field = {
  key: string
  label: string
  type: string
  required: boolean
  options: string[] | null
  validation: { maxLength?: number; min?: number; max?: number } | null
  visibility: { field: string; op: string; value: unknown } | null
}
export type Form = { version: number; sections: { title: string; fields: Field[] }[] }
type Category = { id: string; name: string }

const inputTypes: Record<string, string> = {
  NUMBER: 'number', EMAIL: 'email', MOBILE: 'tel', DATE: 'date', URL: 'url', FILE: 'file', IMAGE: 'file',
}

// A field shows only if the field it depends on is visible and has the expected value
export function visibleKeys(form: Form, values: Record<string, Value>) {
  const visible = new Set<string>()
  for (const field of form.sections.flatMap((s) => s.fields)) {
    const rule = field.visibility
    const current = rule ? values[rule.field] : undefined
    const matches = !rule || (visible.has(rule.field) &&
      (Array.isArray(current) ? current.includes(String(rule.value)) : String(current) === String(rule.value)))
    if (matches) visible.add(field.key)
  }
  return visible
}

export function FieldInput({ field, value, onChange }: { field: Field; value: Value | undefined; onChange: (v: Value) => void }) {
  const text = typeof value === 'string' ? value : ''
  const common = { name: field.key, required: field.required }
  const title = field.required ? field.label : `${field.label} (optional)`
  const options = field.options ?? []

  if (field.type === 'RADIO') {
    return (
      <fieldset>
        <legend>{title}</legend>
        {options.map((option) => (
          <label className="choice" key={option}>
            <input type="radio" {...common} checked={text === option} onChange={() => onChange(option)} />
            {option}
          </label>
        ))}
      </fieldset>
    )
  }

  if (field.type === 'MULTI_SELECT' || (field.type === 'CHECKBOX' && options.length > 0)) {
    const chosen = Array.isArray(value) ? value : []
    return (
      <fieldset>
        <legend>{title}</legend>
        {options.map((option, index) => (
          <label className="choice" key={option}>
            <input type="checkbox" checked={chosen.includes(option)}
              required={field.required && chosen.length === 0 && index === 0}
              onChange={(e) => onChange(e.target.checked ? [...chosen, option] : chosen.filter((o) => o !== option))} />
            {option}
          </label>
        ))}
      </fieldset>
    )
  }

  if (field.type === 'CHECKBOX') {
    return (
      <label className="choice">
        <input type="checkbox" {...common} checked={value === true} onChange={(e) => onChange(e.target.checked)} />
        {title}
      </label>
    )
  }

  if (field.type === 'DROPDOWN') {
    return (
      <label>{title}
        <select {...common} value={text} onChange={(e) => onChange(e.target.value)}>
          <option value="">Choose one</option>
          {options.map((option) => <option key={option}>{option}</option>)}
        </select>
      </label>
    )
  }

  if (field.type === 'TEXTAREA' || field.type === 'ADDRESS') {
    return (
      <label>{title}
        <textarea {...common} rows={3} maxLength={field.validation?.maxLength} value={text}
          onChange={(e) => onChange(e.target.value)} />
      </label>
    )
  }

  const type = inputTypes[field.type] ?? 'text'
  return (
    <label>{title}
      <input {...common} type={type}
        accept={field.type === 'IMAGE' ? 'image/*' : undefined}
        maxLength={field.validation?.maxLength} min={field.validation?.min} max={field.validation?.max}
        value={type === 'file' ? undefined : text}
        onChange={(e) => onChange(e.target.value)} />
    </label>
  )
}

export default function FormPreview() {
  const [categories, setCategories] = useState<Category[]>([])
  const [form, setForm] = useState<Form | null>(null)
  const [values, setValues] = useState<Record<string, Value>>({})
  const [message, setMessage] = useState('')
  const [answers, setAnswers] = useState('')

  useEffect(() => {
    fetch('/v1/public/categories')
      .then((res) => (res.ok ? res.json() : Promise.reject()))
      .then(setCategories)
      .catch(() => setMessage('Could not load categories. Check that the backend is running.'))
  }, [])

  async function choose(id: string) {
    setForm(null)
    setValues({})
    setAnswers('')
    setMessage('')
    if (!id) return
    const res = await fetch(`/v1/public/categories/${id}/forms/REGISTRATION`)
    if (res.ok) setForm(await res.json())
    else setMessage('This category has no published form yet.')
  }

  const visible = form ? visibleKeys(form, values) : new Set<string>()

  function submit(e: FormEvent) {
    e.preventDefault()
    const shown = Object.entries(values).filter(([key]) => visible.has(key))
    setAnswers(JSON.stringify(Object.fromEntries(shown), null, 2))
  }

  return (
    <main className="card">
      <h1>Registration form preview</h1>
      <label>Category
        <select onChange={(e) => choose(e.target.value)}>
          <option value="">Choose a category</option>
          {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
        </select>
      </label>
      {message && <p className="message" role="status">{message}</p>}

      {form && (
        <form onSubmit={submit}>
          {form.sections.map((section) => (
            <section key={section.title}>
              <h2>{section.title}</h2>
              {section.fields.filter((f) => visible.has(f.key)).map((field) => (
                <FieldInput key={field.key} field={field} value={values[field.key]}
                  onChange={(v) => setValues((old) => ({ ...old, [field.key]: v }))} />
              ))}
            </section>
          ))}
          <button>Check answers</button>
        </form>
      )}
      {answers && <pre>{answers}</pre>}
    </main>
  )
}
