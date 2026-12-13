import { expect, test, type Page } from '@playwright/test'

// Defaults match the admin user the backend seeds in the dev profile (application-dev.yaml).
const USERNAME = process.env.E2E_USERNAME ?? 'admin'
const PASSWORD = process.env.E2E_PASSWORD ?? 'password'

const isLoginRequest = (url: string) => url.endsWith('/api/v1/auth/login')

async function submitLogin(page: Page, username: string, password: string) {
  await page.goto('/login')
  await page.getByPlaceholder('Benutzername').fill(username)
  await page.getByPlaceholder('Passwort').fill(password)

  const loginResponse = page.waitForResponse((res) => isLoginRequest(res.url()))
  await page.getByRole('button', { name: 'Anmelden' }).click()
  return loginResponse
}

test('Login mit gültigen Zugangsdaten gibt Zugriff auf das eigene Profil', async ({ page }) => {
  const loginResponse = await submitLogin(page, USERNAME, PASSWORD)
  expect(loginResponse.status()).toBe(200)
  await expect(page).toHaveURL('/')

  const meResponse = page.waitForResponse((res) => res.url().endsWith('/api/v1/user/me'))
  await page.goto('/profile')
  expect((await meResponse).status()).toBe(200)
})

test('Login mit falschem Passwort wird mit 401 abgelehnt', async ({ page }) => {
  const loginResponse = await submitLogin(page, USERNAME, `${PASSWORD}-falsch`)

  expect(loginResponse.status()).toBe(401)
  await expect(page.getByText('Irgendwas ist beim Login schiefgelaufen')).toBeVisible()
  await expect(page).toHaveURL('/login')
})
