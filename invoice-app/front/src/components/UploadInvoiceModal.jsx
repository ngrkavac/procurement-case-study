import { useEffect, useRef, useState } from 'react';
import {
  Button,
  FileButton,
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

const EMPTY = {
  invoice_number: '',
  supplier: '',
  purchase_request_number: '',
  invoice_sum: '',
  invoice_sum_paid: '',
  invoice_status: 'created',
};

export default function UploadInvoiceModal({ opened, onClose, onCreated }) {
  const [form, setForm] = useState(EMPTY);
  const [file, setFile] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [prLookup, setPrLookup] = useState({ loading: false, status: 'idle', pr: null });
  const resetRef = useRef(null);

  const purchaseRequestNumber = form.purchase_request_number;

  // Live PR lookup, same as EditInvoiceModal: whenever a valid PR code is
  // entered, its supplier is authoritative — the backend enforces this on
  // save too, so pre-fill and lock the field here instead of letting the
  // user type a value that would just be overwritten.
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
        setForm((f) => ({ ...f, supplier: data.supplier_name }));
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

  // Read value synchronously before scheduling the state update — React 19
  // + StrictMode invokes functional updaters twice and `e.currentTarget`
  // is nulled out between calls.
  const setField = (k) => (e) => {
    const value = typeof e === 'string' || typeof e === 'number'
      ? e
      : e?.currentTarget?.value ?? '';
    setForm((f) => ({ ...f, [k]: value }));
  };

  const close = () => {
    setForm(EMPTY);
    setFile(null);
    setError(null);
    setPrLookup({ loading: false, status: 'idle', pr: null });
    resetRef.current?.();
    onClose();
  };

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const fd = new FormData();
      fd.append('invoice_number', form.invoice_number);
      fd.append('supplier', form.supplier);
      if (form.purchase_request_number)
        fd.append('purchase_request_number', form.purchase_request_number);
      fd.append('invoice_sum', form.invoice_sum);
      if (form.invoice_sum_paid !== '' && form.invoice_sum_paid != null)
        fd.append('invoice_sum_paid', form.invoice_sum_paid);
      fd.append('invoice_status', form.invoice_status);
      if (file) fd.append('attachment', file);

      await api.post('/invoice', fd);
      onCreated?.();
      close();
    } catch (err) {
      setError(err?.response?.data?.message || 'Could not upload invoice');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      opened={opened}
      onClose={close}
      title={<Text fw={600} size="lg">Upload Invoice</Text>}
      size="lg"
      centered
    >
      <form onSubmit={submit}>
        <Stack gap="md">
          {/* PDF drop zone (clickable Mantine FileButton with a styled label) */}
          <FileButton
            resetRef={resetRef}
            accept="application/pdf"
            onChange={setFile}
          >
            {(props) => (
              <Stack
                {...props}
                bg="gray.0"
                p="lg"
                gap={4}
                align="center"
                style={{
                  borderRadius: 6,
                  border: '1px dashed var(--mantine-color-gray-4)',
                  cursor: 'pointer',
                }}
              >
                <Text size="xl">📄</Text>
                <Text size="sm" fw={500} c="dark.6">
                  {file ? file.name : 'Click to choose invoice PDF'}
                </Text>
                <Text size="xs" c="dimmed">PDF only · max 10 MB</Text>
              </Stack>
            )}
          </FileButton>

          <TextInput
            label="Invoice number"
            placeholder="e.g. INV-2026-0512"
            required
            value={form.invoice_number}
            onChange={setField('invoice_number')}
          />
          <Group grow align="flex-start">
            {prLookup.status === 'found' ? (
              <Input.Wrapper label="Supplier" description="Auto-filled from linked purchase request">
                <Text size="sm" fw={500} py={7}>{form.supplier}</Text>
              </Input.Wrapper>
            ) : (
              <TextInput
                label="Supplier"
                placeholder="Apple Store B2B"
                required
                value={form.supplier}
                onChange={setField('supplier')}
              />
            )}
            <TextInput
              label="Purchase request #"
              placeholder="PR-2"
              value={form.purchase_request_number}
              onChange={setField('purchase_request_number')}
              error={
                prLookup.status === 'not_found'
                  ? 'No purchase request found with this number'
                  : prLookup.status === 'unavailable'
                    ? 'Could not verify right now — pr-app is unavailable'
                    : undefined
              }
              description={prLookup.loading ? 'Looking up purchase request…' : undefined}
            />
          </Group>
          <Group grow align="flex-start">
            <NumberInput
              label="Invoice sum"
              placeholder="11400.00"
              required
              min={0}
              decimalScale={2}
              fixedDecimalScale
              value={form.invoice_sum}
              onChange={setField('invoice_sum')}
            />
            <NumberInput
              label="Paid so far"
              placeholder="0.00"
              min={0}
              decimalScale={2}
              fixedDecimalScale
              value={form.invoice_sum_paid}
              onChange={setField('invoice_sum_paid')}
            />
          </Group>

          <Stack gap={6}>
            <Text size="sm" fw={500} c="dark.7">Initial status</Text>
            <SegmentedControl
              fullWidth
              data={['created', 'prepaid', 'paid']}
              value={form.invoice_status}
              onChange={(v) => setForm((f) => ({ ...f, invoice_status: v }))}
            />
          </Stack>

          {error && <Text c="red" size="sm">{error}</Text>}

          <Group justify="flex-end">
            <Button variant="default" onClick={close} disabled={submitting}>
              Cancel
            </Button>
            <Button type="submit" loading={submitting}>
              Upload invoice
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
