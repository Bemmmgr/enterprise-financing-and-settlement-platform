package io.github.bemmmgr.efsp.funder.infrastructure

import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal fun instruction(id: String, amount: String = "12.34", status: String = "RECEIVED") = """
    INSERT INTO sim.payment_operation
        (operation_id, status, status_sequence, request_payload, financing_ref, amount, currency,
         beneficiary_name, beneficiary_iban, planned_payment_date, execute_by, remittance_info)
    VALUES ('$id', '$status', 1, '{}', 'FIN-1', $amount, 'EUR', 'Test Supplier', 'PL-test',
            DATE '2026-12-01', '2026-12-03T22:59:59Z', 'EFSP FIN-1')
""".trimIndent()

internal fun booking(operation: String, account: String) = """
    INSERT INTO sim.funder_booking (id, operation_id, account_id, amount, currency, booked_at)
    VALUES (gen_random_uuid(), '$operation', '$account', 12.34, 'EUR', now())
""".trimIndent()

internal fun receipt(message: UUID) = """
    INSERT INTO sim.outbox (message_id, topic, message_key, envelope)
    VALUES ('$message', 'funder.payment-reports.v1', 'op-1', '{}')
""".trimIndent()

class SimulatorConstraintTests {
    @Test
    fun D76_messageAndOperationKeysAreIndependent() {
        DatabaseFixture().use { db ->
            db.flyway().migrate()
            db.app().use { app ->
                val message = "INSERT INTO sim.processed_message (message_id) VALUES ('${UUID.randomUUID()}')"
                assertThat(app.execute(message)).isOne()
                app.reject(message, "23505")
                assertThat(app.execute("$message ON CONFLICT (message_id) DO NOTHING")).isZero()
                assertThat(app.execute("INSERT INTO sim.processed_message (message_id) VALUES (gen_random_uuid())")).isOne()

                val insert = instruction("op-1")
                assertThat(app.execute(insert)).isOne()
                app.reject(insert, "23505")
                assertThat(app.execute("$insert ON CONFLICT (operation_id) DO NOTHING")).isZero()

                app.execute("INSERT INTO sim.payment_operation(operation_id,status,status_sequence) VALUES ('early','CANCELLED',1)")
                assertThat(app.execute(instruction("early") + " ON CONFLICT (operation_id) DO NOTHING")).isZero()
                assertThat(app.value("SELECT status FROM sim.payment_operation WHERE operation_id='early'")).isEqualTo("CANCELLED")
                app.reject("UPDATE sim.payment_operation SET status='RECEIVED' WHERE operation_id='early'", "23514")
                app.reject(instruction("bad", status = "UNKNOWN"), "23514")
                app.reject(instruction(" "), "23514")
                for (field in listOf("FIN-1", "Test Supplier", "PL-test")) {
                    app.reject(instruction("bad").replace("'$field'", "E' \\t'"), "23514")
                }
                for (amount in listOf("-1", "0", "0.001", "'NaN'", "'Infinity'", "NULL")) {
                    app.reject(instruction("bad", amount), "23514")
                }
                app.reject("INSERT INTO sim.payment_operation(operation_id,status) VALUES ('none','CANCELLED')", "23502")
            }
        }
    }

    @Test
    fun D76_bookingHasTwoLocalParentsAndOneRowPerOperation() {
        DatabaseFixture().use { db ->
            db.flyway().migrate()
            db.owner().use { owner ->
                val edges = owner.values("""
                    SELECT conrelid::regclass || '->' || confrelid::regclass || ':' || confdeltype::text
                    FROM pg_constraint c
                    JOIN pg_class src ON src.oid=c.conrelid
                    JOIN pg_class dst ON dst.oid=c.confrelid
                    WHERE contype='f' AND (src.relnamespace='sim'::regnamespace OR dst.relnamespace='sim'::regnamespace)
                """)
                assertThat(edges).containsExactlyInAnyOrder(
                    "sim.funder_booking->sim.payment_operation:a", "sim.funder_booking->sim.account:a",
                )
            }
            db.app().use { app ->
                val account = app.value("SELECT id FROM sim.account")
                app.execute(instruction("op-1"))
                app.reject(booking("missing", account), "23503")
                app.reject(booking("op-1", UUID.randomUUID().toString()), "23503")
                val insert = booking("op-1", account)
                assertThat(app.execute(insert)).isOne()
                app.reject(insert, "23505")
                assertThat(app.execute("$insert ON CONFLICT DO NOTHING")).isZero()
            }
            db.owner().use {
                assertThat(it.value("SELECT operation_id FROM sim.funder_booking")).isEqualTo("op-1")
            }
        }
    }

    @Test
    fun outboxIndexesOnlyUnpublishedReceiptsInIdOrder() {
        DatabaseFixture().use { db ->
            db.flyway().migrate()
            db.app().use { app ->
                val index = app.value("""
                    SELECT pg_get_indexdef(indexrelid, 1, true) || ':' || pg_get_expr(indpred, indrelid)
                    FROM pg_index WHERE indrelid='sim.outbox'::regclass AND indisvalid AND indnkeyatts=1
                        AND NOT indisunique AND indexrelid='sim.ix_outbox_unpublished_id'::regclass
                """)
                assertThat(index).isEqualTo("id:(published_at IS NULL)")
                val first = UUID.randomUUID()
                val second = UUID.randomUUID()
                app.execute(receipt(first))
                app.reject(receipt(first), "23505")
                assertThat(app.execute(receipt(first) + " ON CONFLICT (message_id) DO NOTHING")).isZero()
                app.execute(receipt(second))
                val pending = "SELECT message_id FROM sim.outbox WHERE published_at IS NULL ORDER BY id"
                assertThat(app.values(pending)).containsExactly(first.toString(), second.toString())
                assertThat(app.execute("UPDATE sim.outbox SET published_at=now() WHERE message_id='$first'")).isOne()
                assertThat(app.values(pending)).containsExactly(second.toString())
            }
        }
    }
}
