import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import FormPreview from './FormPreview.tsx'
import BusinessRegister from './BusinessRegister.tsx'
import BusinessServices from './BusinessServices.tsx'
import Booking from './Booking.tsx'
import Start from './Start.tsx'
import BusinessProfile from './BusinessProfile.tsx'
import { BusinessAppointments, CustomerAppointments } from './Appointments.tsx'

const pages = {
  '/': Start,
  '/owner': Start,
  '/book': Booking,
  '/account': App,
  '/preview': FormPreview,
  '/business': BusinessRegister,
  '/business/edit': BusinessProfile,
  '/manage': BusinessServices,
  '/manage/appointments': BusinessAppointments,
  '/appointments': CustomerAppointments,
}
const bookingRoute = window.location.pathname.startsWith('/book/')
const Page = bookingRoute ? Booking : pages[window.location.pathname as keyof typeof pages] ?? App

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Page />
  </StrictMode>,
)