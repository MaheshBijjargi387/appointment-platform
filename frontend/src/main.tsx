import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import FormPreview from './FormPreview.tsx'
import BusinessRegister from './BusinessRegister.tsx'
import Start from './Start.tsx'

const pages = { '/': Start, '/owner': Start, '/account': App, '/preview': FormPreview, '/business': BusinessRegister }
const Page = pages[window.location.pathname as keyof typeof pages] ?? App

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Page />
  </StrictMode>,
)