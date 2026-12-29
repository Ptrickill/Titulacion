import { expect, type APIRequestContext } from '@playwright/test';

/** The emails of the application, read from the API of Mailpit. */
interface MessageSummary {
  ID: string;
  Subject: string;
}

export interface Email {
  subject: string;
  text: string;
}

export const CONSENT_SUBJECT = 'Acepte el consentimiento y cree su acceso a Rehab Elite';
export const ACTIVATION_SUBJECT = 'Active su cuenta de Rehab Elite';
export const RESET_SUBJECT = 'Restablezca su contraseña de Rehab Elite';

export class Mailbox {
  constructor(private readonly request: APIRequestContext) {}

  /** Every email sent to an address, the newest first. */
  async subjects(address: string): Promise<string[]> {
    return (await this.search(address)).map((message) => message.Subject);
  }

  /** Waits for an email: some leave in another thread after the response. */
  async receive(address: string, subject: string): Promise<Email> {
    let id: string | undefined;
    await expect
      .poll(
        async () => {
          id = (await this.search(address)).find((message) => message.Subject === subject)?.ID;
          return id !== undefined;
        },
        { message: `email "${subject}"`, timeout: 30_000 },
      )
      .toBe(true);
    const response = await this.request.get(`${this.base()}/api/v1/message/${id}`);
    const message = (await response.json()) as { Subject: string; Text: string };
    return { subject: message.Subject, text: message.Text };
  }

  private async search(address: string): Promise<MessageSummary[]> {
    const response = await this.request.get(`${this.base()}/api/v1/search`, {
      params: { query: `to:"${address}"`, limit: '50' },
    });
    expect(response.ok(), 'Mailpit answers').toBe(true);
    return ((await response.json()) as { messages: MessageSummary[] }).messages;
  }

  private base(): string {
    const url = process.env['E2E_MAIL_URL'];
    if (!url) {
      throw new Error(
        'E2E_MAIL_URL is not set: start the application with npm run e2e or npm run e2e:up',
      );
    }
    return url;
  }
}

/** The one-time link of an email. */
export function linkOf(email: Email): string {
  const link = /https?:\/\/\S+\?token=[\w-]+/.exec(email.text)?.[0];
  if (!link) {
    throw new Error(`The email "${email.subject}" has no link`);
  }
  return link;
}

export function tokenOf(email: Email): string {
  return new URL(linkOf(email)).searchParams.get('token')!;
}

/** The 6-digit code that the patient reads at the reception desk. */
export function codeOf(email: Email): string {
  const code = /\b\d{6}\b/.exec(email.text)?.[0];
  if (!code) {
    throw new Error(`The email "${email.subject}" has no code`);
  }
  return code;
}
