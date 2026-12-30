import './App.css'
import './Start.css'

function Brand() {
  return (
    <a className="brand" href="/" aria-label="Appointly home">
      <span className="brand-mark" aria-hidden="true">a</span>
      appointly
    </a>
  )
}

export default function Start() {
  if (window.location.pathname === '/owner') {
    return (
      <main className="role-page card">
        <Brand />
        <p className="eyebrow">For service providers</p>
        <h1>Grow your business, one appointment at a time.</h1>
        <p className="role-intro">Create your professional profile and make it easier for customers to book with you.</p>
        <div className="tiles">
          <a className="tile" href="/account?role=owner&mode=login">
            <span className="tile-icon" aria-hidden="true">↗</span>
            <strong>Log in</strong>
            <small>Continue to your account</small>
          </a>
          <a className="tile" href="/business">
            <span className="tile-icon" aria-hidden="true">＋</span>
            <strong>Register</strong>
            <small>Set up your business profile</small>
          </a>
        </div>
        <a className="back-link" href="/">← Back to home</a>
      </main>
    )
  }

  return (
    <main className="landing">
      <header className="site-header">
        <Brand />
        <nav aria-label="Main navigation">
          <a href="/owner">For businesses</a>
          <a className="nav-action" href="/account?role=client">Log in <span aria-hidden="true">↗</span></a>
        </nav>
      </header>

      <section className="hero">
        <div className="hero-copy">
          <p className="eyebrow"><span className="eyebrow-dot" />Appointments, made more human</p>
          <h1>Your time.<br /><span>Your people.</span><br />All in one place.</h1>
          <p className="hero-description">
            Book the people and services you trust, or give your business a simpler way to welcome every client.
          </p>
          <div className="hero-actions">
            <a className="primary-button" href="/book">Find an appointment <span aria-hidden="true">→</span></a>
            <a className="text-link" href="/owner">I run a business <span aria-hidden="true">↗</span></a>
          </div>
          <div className="hero-note"><span className="note-check">✓</span> One account. A more organized day.</div>
        </div>

        <div className="hero-visual" aria-label="Illustration of an organized appointment calendar">
          <div className="visual-orbit orbit-one" />
          <div className="visual-orbit orbit-two" />
          <div className="visual-spark spark-one">✳</div>
          <div className="visual-spark spark-two">✳</div>
          <div className="booking-card">
            <div className="booking-head">
              <div><span className="booking-label">YOUR WEEK</span><strong>A little more in sync.</strong></div>
              <span className="booking-menu">•••</span>
            </div>
            <div className="week-grid">
              {['M', 'T', 'W', 'T', 'F', 'S', 'S'].map((day, index) => (
                <span key={`${day}-${index}`}>{day}</span>
              ))}
              {['12', '13', '14', '15', '16', '17', '18'].map((day) => (
                <b className={day === '15' ? 'active-day' : ''} key={day}>{day}</b>
              ))}
            </div>
            <div className="booking-line"><i /><span><strong>Room for what matters</strong><small>Your plans, all together</small></span><b>09:30</b></div>
            <div className="booking-line muted-line"><i /><span><strong>Time well spent</strong><small>A calmer kind of calendar</small></span><b>11:00</b></div>
          </div>
          <div className="floating-note"><span className="floating-check">✓</span><span><strong>It's all set</strong><small>Less back and forth</small></span></div>
        </div>
      </section>

      <section className="value-strip" aria-label="Platform benefits">
        <div><span className="value-icon">01</span><span><strong>Made for every service</strong><small>Flexible for the way you work</small></span></div>
        <div><span className="value-icon">02</span><span><strong>Simple to get started</strong><small>Your essentials, in one place</small></span></div>
        <div><span className="value-icon">03</span><span><strong>Built around your time</strong><small>A smoother booking experience</small></span></div>
      </section>
      <footer className="site-footer"><Brand /><span>Thoughtful scheduling for the work you do.</span></footer>
    </main>
  )
}
