import { useEffect, useState } from 'react';
import {
  Anchor,
  Button,
  Group,
  Input,
  Modal,
  NumberInput,
  SegmentedControl,
  Stack,
  Text,
  TextInput,
} from '@mantine/core';
import { api } from '../api.js';
import StatusBadge from './StatusBadge.jsx';

const fields = ['invoice_number', 'supplier', 'purchase_request_number', 'invoice_sum', 'invoice_sum_paid', 'invoice_status'];

export default function EditInvoiceModal({ invoice, onClose, onUpdated }) {
  const [form, setForm] = useState(null);
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [prLookup, setPrLookup] = useState({ loading: false, status: 'idle', pr: null });

  // Re-seed the form whenever the parent passes a new invoice in.
  useEffect(() => {
    if (invoice) {
      const seeded = {};
      fields.forEach((k) => { seeded[k] = invoice[k] ?? ''; });
      setForm(seeded);
      setError(null);
    } else {
      setForm(null);
    }
  }, [invoice]);

  const purchaseRequestNumber = form?.purchase_request_number;

  useEffect(() => {
    if (!purchaseRequestNumber) {
      setPrLookup({ loading: false, status: 'idle', pr: null });
      return;
    }
    let cancelled = false;
    setPrLookup({ loading: true, status: 'idle', pr: null });
    api
      .get(`/invoice/purchase-requests/${purchaseRequestNumber}`)
      .then(({ data }) => {
        if (cancelled) return;
        setPrLookup({ loading: false, status: 'found', pr: data });
        // The linked PR's supplier is authoritative — the backend enforces
        // this on save too, so reflect it here rather than let the user
        // type a value that will just be overwritten.
        setForm((f) => (f ? { ...f, supplier: data.supplier_name } : f));
      })
      .catch((err) => {
        if (cancelled) return;
        const status = err?.response?.status === 404 ? 'not_found' : 'unavailable';
        setPrLookup({ loading: false, status, pr: null });
      });
    return () => {
      cancelled = true;
    };
  }, [purchaseRequestNumber]);

  if (!invoice || !form) return null;

  // See UploadInvoiceModal for the React-19 + StrictMode reasoning.
  const setField = (k) => (e) => {
    const value = typeof e === 'string' || typeof e === 'number'
      ? e
      : e?.currentTarget?.value ?? '';
    setForm((f) => ({ ...f, [k]: value }));
  };

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    setSaving(true);
    try {
      // Send only the keys that actually changed — PUT is partial.
      const body = {};
      for (const k of fields) {
        if (form[k] !== '' && form[k] !== invoice[k]) body[k] = form[k];
      }
      if (Object.keys(body).length > 0) {
        await api.put(`/invoice/${invoice.id}`, body);
      }
      onUpdated?.();
      onClose();
    } catch (err) {
      setError(err?.response?.data?.message || 'Could not save changes');
    } finally {
      setSaving(false);
    }
  };

  const downloadUrl = `${api.defaults.baseURL}/invoice/${invoice.id}/attachment`;

  return (
    <Modal
      opened={!!invoice}
      onClose={onClose}
      size="lg"
      centered
      title={
        <Group gap="sm">
          <Text fw={600} size="lg">{invoice.invoice_number}</Text>
          <StatusBadge status={form.invoice_status || invoice.invoice_status} />
        </Group>
      }
    >
      <form onSubmit={submit}>
        <Stack gap="md">
          {/* Attachment preview */}
          {invoice.attachment_filename ? (
            <Group
              justify="space-between"
              align="center"
              bg="gray.0"
              p="sm"
              style={{ borderRadius: 6 }}
            >
              <Group gap="sm" align="center">
                <Text size="xl">📎</Text>
                <Stack gap={0}>
                  <Text size="sm" fw={500}>{invoice.attachment_filename}</Text>
                  <Text size="xs" c="dimmed">
                    uploaded by {invoice.uploaded_by || 'unknown'} on{' '}
                    {invoice.created_at ? new Date(invoice.created_at).toLocaleDateString() : '—'}
                  </Text>
                </Stack>
              </Group>
              <Anchor href={downloadUrl} target="_blank" rel="noopener" size="sm">
                Download
              </Anchor>
            </Group>
          ) : (
            <Text size="sm" c="dimmed">No attachment uploaded.</Text>
          )}

          <Group grow align="flex-start">
            <TextInput
              label="Invoice number"
              value={form.invoice_number}
              onChange={setField('invoice_number')}
            />
            {prLookup.status === 'found' ? (
              <Input.Wrapper label="Supplier" description="Auto-filled from linked purchase request">
                <Text size="sm" fw={500} py={7}>{form.supplier}</Text>
              </Input.Wrapper>
            ) : (
              <TextInput
                label="Supplier"
                value={form.supplier}
                onChange={setField('supplier')}
              />
            )}
          </Group>
          <Group grow align="flex-start">
            <TextInput
              label="Purchase request #"
              value={form.purchase_request_number}
              onChange={setField('purchase_request_number')}
            />
            <NumberInput
              label="Invoice sum"
              min={0}
              decimalScale={2}
              fixedDecimalScale
              value={form.invoice_sum}
              onChange={setField('invoice_sum')}
            />
            <NumberInput
              label="Paid"
              min={0}
              decimalScale={2}
              fixedDecimalScale
              value={form.invoice_sum_paid}
              onChange={setField('invoice_sum_paid')}
            />
          </Group>

          <Stack gap={6}>
            <Text size="sm" fw={500} c="dark.7">Status</Text>
            <SegmentedControl
              fullWidth
              data={['created', 'prepaid', 'paid']}
              value={form.invoice_status}
              onChange={(v) => setForm((f) => ({ ...f, invoice_status: v }))}
            />
          </Stack>

          {/* Linked PR card — live lookup against pr-app-back's internal
              endpoint (proxied through this backend), so the name/status
              shown here reflects the PR's current state, not just the
              stored string. */}
          {form.purchase_request_number && (
            <Stack
              bg="rgba(34, 139, 230, 0.1)"
              p="sm"
              gap={4}
              style={{ borderRadius: 6 }}
            >
              <Text size="xs" fw={600} c="dark.7">Linked purchase request</Text>
              <Text size="sm" c="dark.7">{form.purchase_request_number}</Text>
              {prLookup.loading && (
                <Text size="xs" c="dimmed">Looking up purchase request…</Text>
              )}
              {prLookup.status === 'found' && (
                <Group gap="xs">
                  <Text size="sm" c="dark.7">{prLookup.pr.request_name}</Text>
                  <StatusBadge status={prLookup.pr.request_approval_status} />
                </Group>
              )}
              {prLookup.status === 'not_found' && (
                <Text size="xs" c="red">
                  No purchase request found with this number.
                </Text>
              )}
              {prLookup.status === 'unavailable' && (
                <Text size="xs" c="dimmed">
                  Could not verify right now — pr-app is unavailable.
                </Text>
              )}
            </Stack>
          )}

          {error && <Text c="red" size="sm">{error}</Text>}

          <Group justify="flex-end">
            <Button variant="default" onClick={onClose} disabled={saving}>
              Cancel
            </Button>
            <Button type="submit" loading={saving}>
              Save changes
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
