import { PublicHeader, PublicFooter } from '../components/layout/PublicLayout';

const docs = {
  terms: {
    title: 'Terms of Service',
    sections: [
      ['Your files', 'You keep ownership of everything you upload. You give CloudVault only the permissions needed to store, process and deliver your files to you and the people you share with.'],
      ['Acceptable use', 'Don\'t use CloudVault to store or distribute malware, illegal content, or material that infringes others\' rights. We may suspend accounts that put other customers or the service at risk.'],
      ['Plans and billing', 'Paid plans renew monthly until cancelled. If a renewal payment fails you have a grace period; after that, uploads pause until payment is made. Downgrading never deletes files.'],
      ['Fair use', 'Each plan includes a monthly download allowance to keep the service fast for everyone. Storage limits are enforced at upload time.'],
      ['Termination', 'You can cancel at any time from Billing. You can export your files before closing your account.'],
    ],
  },
  privacy: {
    title: 'Privacy Policy',
    sections: [
      ['What we collect', 'Account details (name, email), file metadata, billing records, and security logs such as sign-in IP addresses and device information.'],
      ['How files are protected', 'Files are stored in private object storage, encrypted in transit and at rest. Access uses short-lived links issued only after permission checks. Support staff can see metadata but not file contents.'],
      ['Payments', 'Card and UPI details are handled by our payment provider. CloudVault never stores your card number.'],
      ['Sharing', 'When you create a share link, anyone with the link (and password, if set) can access that file until it expires or you revoke it.'],
      ['Your rights', 'You can access, correct, export or delete your data. Contact support from Settings → Help & support.'],
    ],
  },
} as const;

export default function Legal({ doc }: { doc: keyof typeof docs }) {
  const d = docs[doc];
  return (
    <div className="flex min-h-screen flex-col bg-white">
      <PublicHeader />
      <main className="mx-auto w-full max-w-3xl flex-1 px-4 py-12">
        <h1 className="text-3xl font-bold text-navy-900">{d.title}</h1>
        <p className="mt-2 text-sm text-slate-500">Template text for the MVP. Have counsel review before launch.</p>
        {d.sections.map(([h, body]) => (
          <section key={h} className="mt-8"><h2 className="text-lg font-semibold text-navy-900">{h}</h2><p className="mt-2 leading-relaxed text-slate-600">{body}</p></section>
        ))}
      </main>
      <PublicFooter />
    </div>
  );
}
