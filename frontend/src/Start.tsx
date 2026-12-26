import './App.css'
import './Start.css'

export default function Start() {
  if (window.location.pathname === '/owner') {
    return (
      <main className="card">
        <h1>Business owner</h1>
        <div className="tiles">
          <a className="tile" href="/account?role=owner&mode=login"><span>🔑</span>Log in</a>
          <a className="tile" href="/business"><span>📝</span>Register</a>
        </div>
        <p><a href="/">Back</a></p>
      </main>
    )
  }

  return (
    <main className="card">
      <h1>How will you use the app?</h1>
      <div className="tiles">
        <a className="tile" href="/owner"><span>🏢</span>I own a business</a>
        <a className="tile" href="/account?role=client"><span>📅</span>I want to book</a>
      </div>
    </main>
  )
}