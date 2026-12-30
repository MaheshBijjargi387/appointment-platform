# Appointly

Appointly is an appointment-booking platform that connects customers with service
providers. Customers can discover businesses, book appointments, and manage their
upcoming visits. Business owners can publish a profile, manage services and
availability, and handle appointments.

## Frontend

The frontend is built with React, TypeScript, and Vite.

### Getting started

1. Install [Node.js](https://nodejs.org/).
2. From this directory, install the dependencies:

   ```sh
   npm install
   ```

3. Start the development server:

   ```sh
   npm run dev
   ```

The Vite development server proxies `/v1` API requests to the backend at
`http://localhost:8080`. Start the backend before using features that require
API access.

### Available commands

```sh
npm run dev      # Start the development server
npm run build    # Type-check and build for production
npm run lint     # Lint the frontend
npm run preview  # Preview the production build
```
