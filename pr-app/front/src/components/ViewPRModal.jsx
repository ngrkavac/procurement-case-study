import { useEffect, useState } from 'react';
import {
  Button,
  Divider,
  Group,
  Modal,
  SimpleGrid,
  Stack,
  Text,
} from '@mantine/core';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import StatusBadge from './StatusBadge.jsx';

const FieldRow = ({ label, value }) => (
  <Stack gap={2}>
    <Text size="xs" fw={500} c="dimmed">
      {label}
    </Text>
    <Text size="md" c="dark.7" style={{ whiteSpace: 'pre-wrap' }}>
      {value}
    </Text>
  </Stack>
);

export default function ViewPRModal({ pr, onClose, onUpdated }) {
  const { user } = useAuth();
  const [updating, setUpdating] = useState(false);
  const [error, setError] = useState(null);
  const [invoicesState, setInvoicesState] = useState({
    loading: true,
    available: true,
    invoices: [],
  });

  useEffect(() => {
    if (!pr) return;
    let cancelled = false;
    setInvoicesState({ loading: true, available: true, invoices: [] });
    api
      .get(`/purchase-request/${pr.id}/invoices`)
      .then(({ data }) => {
        if (cancelled) return;
        setInvoicesState({
          loading: false,
          available: data.available,
          invoices: data.invoices,
        });
      })
      .catch(() => {
        if (cancelled) return;
        setInvoicesState({ loading: false, available: false, invoices: [] });
      });
    return () => {
      cancelled = true;
    };
  }, [pr?.id]);

  if (!pr) return null;

  // --- Role-aware action gating ---
  // Only the request author can send "initiated" → "sent for approval".
  // Only finance users can approve/reject when status is "sent for approval".
  // Once approved or rejected, no more transitions.
  const isAuthor = user?.username === pr.request_author;
  const isFinance = user?.role === 'finance';
  const status = pr.request_approval_status;

  const canSendForApproval = isAuthor && status === 'initiated';
  const canApproveOrReject = isFinance && status === 'sent for approval';

  // Reconciliation: every linked invoice counts, regardless of its status —
  // there's no rejected/cancelled invoice_status to exclude. Invoiced and
  // paid are shown separately rather than netted into one "remaining"
  // figure, since they answer different questions (how much has been
  // billed vs. how much has actually been paid out).
  const requestedAmount = Number(pr.requested_amount) || 0;
  const totalInvoiced = invoicesState.invoices.reduce(
    (sum, invoice) => sum + (Number(invoice.invoice_sum) || 0),
    0
  );
  const totalPaid = invoicesState.invoices.reduce(
    (sum, invoice) => sum + (Number(invoice.invoice_sum_paid) || 0),
    0
  );
  const money = (n) => `$${n.toFixed(2)}`;

  const transition = async (newStatus) => {
    setError(null);
    setUpdating(true);
    try {
      await api.put(`/purchase-request/${pr.id}`, {
        request_approval_status: newStatus,
      });
      onUpdated?.();
      onClose();
    } catch (err) {
      setError(err?.response?.data?.detail || 'Could not update status');
    } finally {
      setUpdating(false);
    }
  };

  const exportPdf = () => {
    window.open(
      `${api.defaults.baseURL}/purchase-request/${pr.id}/pdf`,
      '_blank',
      'noopener'
    );
  };

  // Helper note above the action row — explains what the user can do.
  let note = null;
  if (canSendForApproval) {
    note = {
      title: 'You are the request author',
      body: 'You can send for approval when you are ready. Once finance approves it, you can send the PR PDF to the supplier.',
    };
  } else if (canApproveOrReject) {
    note = {
      title: 'Awaiting your approval',
      body: 'You are a finance reviewer. Approve to allow the requester to send the PR to the supplier. Rejecting returns the request to the author.',
    };
  }

  return (
    <Modal
      opened={!!pr}
      onClose={onClose}
      size="lg"
      centered
      title={
        <Group gap="sm">
          <Text fw={600} size="lg">
            {pr.request_code}
          </Text>
          <StatusBadge status={status} />
        </Group>
      }
    >
      <Stack gap="md">
        <FieldRow label="Request name" value={pr.request_name} />
        <SimpleGrid cols={2} spacing="md">
          <FieldRow label="Author" value={pr.request_author} />
          <FieldRow label="Code" value={pr.request_code} />
          <FieldRow label="Supplier" value={pr.supplier_name} />
          <FieldRow label="Supplier email" value={pr.supplier_email} />
          <FieldRow label="Requested amount" value={money(requestedAmount)} />
        </SimpleGrid>
        <FieldRow label="Request details" value={pr.request_details} />

        <Stack gap={4}>
          <Group justify="space-between" align="baseline">
            <Text size="xs" fw={500} c="dimmed">
              Linked invoices
            </Text>
            {invoicesState.available && invoicesState.invoices.length > 0 && (
              <Group gap="md">
                <Text size="xs" c="dimmed">
                  Invoiced{' '}
                  <Text span fw={600} c={totalInvoiced > requestedAmount ? 'red' : 'dark.7'}>
                    {money(totalInvoiced)}
                  </Text>
                </Text>
                <Text size="xs" c="dimmed">
                  Paid{' '}
                  <Text span fw={600} c={totalPaid > requestedAmount ? 'red' : 'dark.7'}>
                    {money(totalPaid)}
                  </Text>
                </Text>
              </Group>
            )}
          </Group>
          {invoicesState.loading ? (
            <Text size="sm" c="dimmed">
              Loading…
            </Text>
          ) : !invoicesState.available ? (
            <Text size="sm" c="dimmed">
              Invoices unavailable right now.
            </Text>
          ) : invoicesState.invoices.length === 0 ? (
            <Text size="sm" c="dimmed">
              No linked invoices yet.
            </Text>
          ) : (
            <Stack gap={6}>
              {invoicesState.invoices.map((invoice) => (
                <Group key={invoice.id} justify="space-between" bg="gray.0" p="xs" style={{ borderRadius: 4 }}>
                  <Text size="sm">{invoice.invoice_number}</Text>
                  <Text size="sm" c="dimmed">
                    {invoice.invoice_status} · {invoice.invoice_sum}
                  </Text>
                </Group>
              ))}
            </Stack>
          )}
        </Stack>

        {note && (
          <Stack bg="gray.0" p="sm" gap={2} style={{ borderRadius: 4 }}>
            <Text size="xs" fw={600} c="dimmed">
              {note.title}
            </Text>
            <Text size="xs" c="dimmed">
              {note.body}
            </Text>
          </Stack>
        )}

        {error && (
          <Text c="red" size="sm">
            {error}
          </Text>
        )}

        <Divider />

        <Group justify="space-between">
          <Button variant="default" onClick={exportPdf}>
            PDF
          </Button>
          <Group gap="sm">
            {canSendForApproval && (
              <Button
                color="teal"
                onClick={() => transition('sent for approval')}
                loading={updating}
              >
                Send for approval
              </Button>
            )}
            {canApproveOrReject && (
              <>
                <Button
                  color="red"
                  variant="outline"
                  onClick={() => transition('rejected')}
                  loading={updating}
                >
                  Reject
                </Button>
                <Button
                  color="teal"
                  onClick={() => transition('approved')}
                  loading={updating}
                >
                  Approve
                </Button>
              </>
            )}
          </Group>
        </Group>
      </Stack>
    </Modal>
  );
}
