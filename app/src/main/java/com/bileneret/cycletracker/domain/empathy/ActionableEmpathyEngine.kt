package com.bileneret.cycletracker.domain.empathy

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.domain.empathy.EmpathySupportAction as SupportAction
import com.bileneret.cycletracker.services.CyclePhase
import java.util.UUID

/**
 * Категорії тактичних дій турботи для партнера.
 */
@Keep
enum class ActionCategory {
    BUY,   // Що купити / принести
    DO,    // Що зробити просто зараз
    AVOID  // Чого категорично уникати
}

/**
 * Конкретний пункт тактичного чек-листа турботи.
 */
@Keep
@Immutable
data class EmpathyActionItem(
    val id: String,
    val text: String,
    val category: ActionCategory,
    val isCrucial: Boolean = false,
    val isCompleted: Boolean = false
)

/**
 * Повний структурований план дій турботи для екрана партнера.
 */
@Keep
@Immutable
data class PartnerActionablePlan(
    val headline: String,
    val toneDescription: String,
    val items: List<EmpathyActionItem>
)

/**
 * ActionableEmpathyEngine — єдиний клініко-побутовий двигун тактичної турботи та емпатії.
 * Формує персоналізований чек-лист для партнера на основі:
 * 1. Активного SOS-сигналу потреб дівчини (Need Beacon).
 * 2. Об'єктивних маркерів стану дня (енергія, приймання знеболювального, вода).
 * 3. Залогованих симптомів дня.
 * 4. Поточної фази циклу (природного або на тлі КОК).
 *
 * Інваріанти:
 * - Підсумковий список — рівно 3 пункти: по одній дії на категорії DO, BUY і AVOID
 *   (якщо активний SOS-маяк, його пункт займає перше місце, інші категорії зберігаються).
 * - Дія за активним SOS-маяком (isCrucial = true) завжди стоїть на першій позиції.
 * - За Emergency Mute або маяка «Хочу побути в тишині» план містить лише
 *   тактовний режим тиші/спокою: жодних ACTIVE_DATE/ROMANCE і фазових сценаріїв.
 */
class ActionableEmpathyEngine {

    fun generateActionPlan(
        phase: CyclePhase,
        symptoms: List<String> = emptyList(),
        activeBeacon: ActiveNeedBeacon? = null,
        energyLevel: String = "",
        pillsCount: Int = 0,
        waterCount: Int = 0,
        completedActionIds: Set<String> = emptySet(),
        isEmergencyMute: Boolean = false,
        hasDataToday: Boolean = true
    ): PartnerActionablePlan {
        val effectiveBeacon = activeBeacon?.takeIf { !it.isResolved && !it.isExpired() }

        // B5-P1-11 / B5-P2-02: режим тиші (mute) і запит тиші виключають романтику та
        // активні сценарії — навіть якщо фаза циклу виглядає «ресурсною».
        if (isEmergencyMute || effectiveBeacon?.type == BeaconType.NEED_SILENCE) {
            return generateQuietPlan(effectiveBeacon, completedActionIds)
        }

        // 1. Визначення заголовка й тональності плану
        val (headline, toneDescription) = resolveHeadlineAndTone(phase, effectiveBeacon)

        // 2. Збір кандидатів за категоріями
        val candidateBuy = mutableListOf<EmpathyActionItem>()
        val candidateDo = mutableListOf<EmpathyActionItem>()
        val candidateAvoid = mutableListOf<EmpathyActionItem>()

        var crucialBeaconItem: EmpathyActionItem? = null

        // --- Рівень 1: SOS-маяк потреб (найвищий пріоритет) ---
        if (effectiveBeacon != null) {
            val (beaconItem, companionItems) = createBeaconItems(effectiveBeacon)
            crucialBeaconItem = beaconItem

            when (beaconItem.category) {
                ActionCategory.BUY -> candidateBuy.add(beaconItem)
                ActionCategory.DO -> candidateDo.add(beaconItem)
                ActionCategory.AVOID -> candidateAvoid.add(beaconItem)
            }

            for (comp in companionItems) {
                when (comp.category) {
                    ActionCategory.BUY -> candidateBuy.add(comp)
                    ActionCategory.DO -> candidateDo.add(comp)
                    ActionCategory.AVOID -> candidateAvoid.add(comp)
                }
            }
        }

        // --- Рівень 1.5: Об'єктивні біомаркери (енергія, знеболювальне, вода) ---
        val stateItems = createStateSignalItems(energyLevel, pillsCount, waterCount, hasDataToday)
        for (item in stateItems) {
            when (item.category) {
                ActionCategory.BUY -> candidateBuy.add(item)
                ActionCategory.DO -> candidateDo.add(item)
                ActionCategory.AVOID -> candidateAvoid.add(item)
            }
        }

        // --- Рівень 2: Симптоми дня (середній пріоритет) ---
        val symptomItems = createSymptomItems(symptoms)
        for (item in symptomItems) {
            when (item.category) {
                ActionCategory.BUY -> candidateBuy.add(item)
                ActionCategory.DO -> candidateDo.add(item)
                ActionCategory.AVOID -> candidateAvoid.add(item)
            }
        }

        // --- Рівень 3: Фаза циклу (базовий контекст) ---
        val phaseItems = createPhaseItems(phase)
        for (item in phaseItems) {
            when (item.category) {
                ActionCategory.BUY -> candidateBuy.add(item)
                ActionCategory.DO -> candidateDo.add(item)
                ActionCategory.AVOID -> candidateAvoid.add(item)
            }
        }

        // 3. Суворий ліміт рекомендацій: строго 3 пункти (по одному на DO, BUY, AVOID)
        val actionItem = if (crucialBeaconItem?.category == ActionCategory.DO) {
            crucialBeaconItem
        } else {
            candidateDo.firstOrNull { it.id != crucialBeaconItem?.id && !it.text.equals(crucialBeaconItem?.text, ignoreCase = true) }
        }

        val purchaseItem = if (crucialBeaconItem?.category == ActionCategory.BUY) {
            crucialBeaconItem
        } else {
            candidateBuy.firstOrNull { it.id != crucialBeaconItem?.id && !it.text.equals(crucialBeaconItem?.text, ignoreCase = true) }
        }

        val avoidItem = if (crucialBeaconItem?.category == ActionCategory.AVOID) {
            crucialBeaconItem
        } else {
            candidateAvoid.firstOrNull { it.id != crucialBeaconItem?.id && !it.text.equals(crucialBeaconItem?.text, ignoreCase = true) }
        }

        // Інваріант: дія за активним маяком ЗАВЖДИ стоїть на першій позиції
        val selectedItems = if (crucialBeaconItem != null) {
            listOfNotNull(
                crucialBeaconItem,
                if (crucialBeaconItem.category != ActionCategory.DO) actionItem else null,
                if (crucialBeaconItem.category != ActionCategory.BUY) purchaseItem else null,
                if (crucialBeaconItem.category != ActionCategory.AVOID) avoidItem else null
            )
        } else {
            listOfNotNull(actionItem, purchaseItem, avoidItem)
        }

        val cappedItems = selectedItems
            .distinctBy { it.category }
            .take(3)
            .map { item ->
                item.copy(isCompleted = completedActionIds.contains(item.id))
            }

        return PartnerActionablePlan(
            headline = headline,
            toneDescription = toneDescription,
            items = cappedItems
        )
    }

    private fun createStateSignalItems(
        energyLevel: String,
        pillsCount: Int,
        waterCount: Int,
        hasDataToday: Boolean
    ): List<EmpathyActionItem> {
        val items = mutableListOf<EmpathyActionItem>()
        val normalizedEnergy = energyLevel.trim().uppercase()

        if (pillsCount > 0) {
            items.add(
                EmpathyActionItem(
                    id = "state_pills_do",
                    text = "Дізнатися, чи подіяло знеболювальне, і принести склянку свіжої води",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "state_pills_avoid",
                    text = "Не пропонувати терпіти біль і не знецінювати дискомфорт",
                    category = ActionCategory.AVOID
                )
            )
        }

        if (normalizedEnergy in listOf("CROSSED", "EMPTY")) {
            items.add(
                EmpathyActionItem(
                    id = "state_energy_low_do",
                    text = "Взяти домашні справи на себе й створити умови для раннього сну",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "state_energy_low_buy",
                    text = "Приготувати або замовити ситну теплу вечерю",
                    category = ActionCategory.BUY
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "state_energy_low_avoid",
                    text = "Не навантажувати складними побутовими питаннями та прийняттям рішень",
                    category = ActionCategory.AVOID
                )
            )
        }

        // B5-P3-03: waterCount == 0 без відмітки дня — це відсутність логу, а не дефіцит води.
        if (waterCount == 0 && hasDataToday && normalizedEnergy.isNotBlank()) {
            items.add(
                EmpathyActionItem(
                    id = "state_water_do",
                    text = "Налити й принести склянку свіжої чистої води",
                    category = ActionCategory.DO
                )
            )
        }

        return items
    }

    /**
     * Тактовний план для режиму тиші: лише простір, спокій і побутове розвантаження.
     * Жодних фазових, романтичних або «активних» рекомендацій (B5-P1-11, B5-P2-02).
     */
    private fun generateQuietPlan(
        beacon: ActiveNeedBeacon?,
        completedActionIds: Set<String>
    ): PartnerActionablePlan {
        val items = mutableListOf<EmpathyActionItem>()

        if (beacon != null) {
            val (primary, companions) = createBeaconItems(beacon)
            items.add(primary)
            // По одному супутнику на відсутні категорії — без розширення плану.
            val usedCategories = mutableSetOf(primary.category)
            companions.forEach { companion ->
                if (companion.category !in usedCategories && items.size < 3) {
                    items.add(companion)
                    usedCategories.add(companion.category)
                }
            }
            val noteSuffix = beacon.note?.takeIf { it.isNotBlank() }?.let { " • «$it»" } ?: ""
            return PartnerActionablePlan(
                headline = "${beacon.type.emoji} Партнерка просить: ${beacon.type.title}",
                toneDescription = "${beacon.type.subtitle}$noteSuffix",
                items = items.map { it.copy(isCompleted = completedActionIds.contains(it.id)) }
            )
        }

        items.add(
            EmpathyActionItem(
                id = "quiet_do",
                text = "Дати їй особистий простір: тиша, приглушене світло, жодних запитань",
                category = ActionCategory.DO
            )
        )
        items.add(
            EmpathyActionItem(
                id = "quiet_buy",
                text = "Замовити готову їжу, щоб позбавити її від домашніх справ",
                category = ActionCategory.BUY
            )
        )
        items.add(
            EmpathyActionItem(
                id = "quiet_avoid",
                text = "Не ініціювати розмови, не вимагати уваги й не ображатися на мовчання",
                category = ActionCategory.AVOID
            )
        )

        return PartnerActionablePlan(
            headline = "🕊️ Режим тиші: партнерка просить простору",
            toneDescription = "Зараз їй потрібен спокій без обговорень. Найкраща турбота — спокійна атмосфера й відсутність тиску.",
            items = items.map { it.copy(isCompleted = completedActionIds.contains(it.id)) }
        )
    }

    /**
     * Нейтральний план для випадку «фаза прихована політикою приватності» (B5-P0-02):
     * лише маяк, об'єктивні сигнали, симптоми та загальні дії турботи.
     * Жодних фазових і романтичних сценаріїв — фаза партнеру невідома.
     */
    fun generatePhaseNeutralPlan(
        symptoms: List<String> = emptyList(),
        activeBeacon: ActiveNeedBeacon? = null,
        energyLevel: String = "",
        pillsCount: Int = 0,
        waterCount: Int = 0,
        completedActionIds: Set<String> = emptySet(),
        hasDataToday: Boolean = true
    ): PartnerActionablePlan {
        val effectiveBeacon = activeBeacon?.takeIf { !it.isResolved && !it.isExpired() }
        if (effectiveBeacon?.type == BeaconType.NEED_SILENCE) {
            return generateQuietPlan(effectiveBeacon, completedActionIds)
        }

        val buyCandidates = mutableListOf<EmpathyActionItem>()
        val doCandidates = mutableListOf<EmpathyActionItem>()
        val avoidCandidates = mutableListOf<EmpathyActionItem>()
        var crucial: EmpathyActionItem? = null

        if (effectiveBeacon != null) {
            val (primary, companions) = createBeaconItems(effectiveBeacon)
            crucial = primary
            (listOf(primary) + companions).forEach { item ->
                when (item.category) {
                    ActionCategory.BUY -> buyCandidates.add(item)
                    ActionCategory.DO -> doCandidates.add(item)
                    ActionCategory.AVOID -> avoidCandidates.add(item)
                }
            }
        }

        (createStateSignalItems(energyLevel, pillsCount, waterCount, hasDataToday) + createSymptomItems(symptoms))
            .forEach { item ->
                when (item.category) {
                    ActionCategory.BUY -> buyCandidates.add(item)
                    ActionCategory.DO -> doCandidates.add(item)
                    ActionCategory.AVOID -> avoidCandidates.add(item)
                }
            }

        // Нейтральний фолбек — працює без знання фази.
        doCandidates.add(
            EmpathyActionItem(
                id = "neutral_do",
                text = "Спитати, що їй потрібно просто зараз, і виконати прохання без суперечок",
                category = ActionCategory.DO
            )
        )
        buyCandidates.add(
            EmpathyActionItem(
                id = "neutral_buy",
                text = "Принести воду або її улюблений теплий напій",
                category = ActionCategory.BUY
            )
        )
        avoidCandidates.add(
            EmpathyActionItem(
                id = "neutral_avoid",
                text = "Не вгадувати фазу циклу й не розпитувати про день менструації",
                category = ActionCategory.AVOID
            )
        )

        val selected = crucial?.let { primary ->
            listOfNotNull(
                primary,
                if (primary.category != ActionCategory.DO) doCandidates.firstOrNull { it.id != primary.id } else null,
                if (primary.category != ActionCategory.BUY) buyCandidates.firstOrNull { it.id != primary.id } else null,
                if (primary.category != ActionCategory.AVOID) avoidCandidates.firstOrNull { it.id != primary.id } else null
            )
        } ?: listOfNotNull(doCandidates.firstOrNull(), buyCandidates.firstOrNull(), avoidCandidates.firstOrNull())

        return PartnerActionablePlan(
            headline = "🌿 Турбота без здогадів про фазу",
            toneDescription = "Фаза циклу прихована налаштуваннями приватності. Орієнтуйтеся на її слова, " +
                "дозволені сигнали самопочуття та прямі прохання.",
            items = selected
                .distinctBy { it.category }
                .take(3)
                .map { it.copy(isCompleted = completedActionIds.contains(it.id)) }
        )
    }


    fun evaluate(context: EmpathyContext): EmpathyRadarData {
        // Пріоритет 1 (Режим тиші — Emergency Mute)
        if (context.isEmergencyMute) {
            return EmpathyRadarData(
                statusTitle = "Режим особистого перезавантаження",
                adviceText = "Партнерка увімкнула режим тиші. Їй потрібен особистий простір без зайвих запитань. Найкраща підтримка — створити спокійну атмосферу й не ініціювати складних тем.",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.SPACE, "Дати простір", "🕊️")
                ),
                severityLevel = SeverityLevel.MUTE
            )
        }

        val policy = context.sharingPolicy
        val doc = context.todayDoc

        // Zero-Knowledge: фаза прихована налаштуваннями приватності?
        val effectivePhase = if (policy.sharePhase) context.phase else CyclePhase.FOLLICULAR

        // Аналіз енергії та сну: енергія — shareEnergy, сон — окремий shareSleep (C6).
        val normalizedEnergy = if (policy.shareEnergy) doc?.energyLevel?.trim()?.uppercase().orEmpty() else ""
        val sleepMinutes = if (policy.shareSleep) doc?.sleepMinutes else null

        // Аналіз симптомів (лише якщо дозволено shareSymptoms)
        val symptoms = if (policy.shareSymptoms) {
            (doc?.symptoms.orEmpty() + doc?.quickSymptoms.orEmpty()).map { it.lowercase().trim() }
        } else {
            emptyList()
        }

        val hasFatigueSymptoms = symptoms.any { s ->
            s.contains("втом") || s.contains("слаб") || s.contains("сонлив") ||
                s.contains("мігрен") || s.contains("головн") || s.contains("важко")
        }

        val hasSleepDeficit = sleepMinutes != null && sleepMinutes < 390L // Менше 6.5 годин
        val hasLowEnergy = normalizedEnergy in listOf("CROSSED", "EMPTY", "HALF")

        // Пріоритет 2 (Лютеїнова фаза + Недосип / Спад сил)
        if (effectivePhase == CyclePhase.LUTEAL && (hasSleepDeficit || hasLowEnergy || hasFatigueSymptoms)) {
            return EmpathyRadarData(
                statusTitle = "Критичний дефіцит енергії та сенсорна чутливість",
                adviceText = "Енергія на нулі, больовий поріг знижений. Ідеальний вечір, щоб приготувати чай, замовити улюблену вечерю й повністю розвантажити її від побутових справ.",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.FOOD, "Замовити вечерю", "🍕"),
                    SupportAction(SupportActionType.TEA, "Зробити чай", "☕"),
                    SupportAction(SupportActionType.REST, "Взяти побут на себе", "🛋️")
                ),
                severityLevel = SeverityLevel.HIGH
            )
        }

        // Пріоритет 3 (Менструальна фаза)
        // C6: мажучі виділення (SPOTTING) не є менструацією й не повинні запускати
        // менструальну пораду, навіть якщо прийшов isPeriodDay = true.
        val flow = com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc?.flowIntensity)
        val isPeriodDay = (doc?.isPeriodDay == true &&
            flow != com.bileneret.cycletracker.data.model.log.BleedingIntensity.SPOTTING) || flow.isPeriod
        if (effectivePhase == CyclePhase.MENSTRUAL || (policy.sharePhase && isPeriodDay)) {
            return EmpathyRadarData(
                statusTitle = "Пік простагландинів і фізичного дискомфорту",
                adviceText = "Гострі спазми й утомлюваність. Запропонуй плед/грілку, гарячий чай, поцікався самопочуттям і позбав від необхідності приймати рішення.",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.WARMTH, "Запропонувати плед/грілку", "🧣"),
                    SupportAction(SupportActionType.TEA, "Гарячий чай", "🫖"),
                    SupportAction(SupportActionType.MEDICINE, "Спитати про знеболювальне", "💊"),
                    SupportAction(SupportActionType.HUG, "М'яко обійняти", "🫂")
                ),
                severityLevel = SeverityLevel.HIGH
            )
        }

        // Пріоритет 4 (Фолікулярна фаза + Висока енергія)
        val hasHighEnergy = normalizedEnergy in listOf("FULL", "LIGHTNING")
        if (effectivePhase == CyclePhase.FOLLICULAR && hasHighEnergy) {
            return EmpathyRadarData(
                statusTitle = "Естрогенове піднесення й пік сил",
                adviceText = "Чудовий настрій і запас бадьорості. Вдалий момент кликати на прогулянку, активне побачення чи планувати спільні подорожі!",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.ACTIVE_DATE, "Запросити на побачення", "✨"),
                    SupportAction(SupportActionType.WALK, "Вийти на прогулянку", "🌿")
                ),
                severityLevel = SeverityLevel.NORMAL
            )
        }

        // Пріоритет 5 (Овуляторне вікно)
        if (effectivePhase == CyclePhase.OVULATORY) {
            return EmpathyRadarData(
                statusTitle = "Пік товариськості та емоційної близькості",
                adviceText = "Час відкритості й емоційного контакту. Прояви романтичну ініціативу й проведіть вечір удвох.",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.ROMANCE, "Романтичний вечір", "🕯️"),
                    SupportAction(SupportActionType.HUG, "Зробити сюрприз", "🎁")
                ),
                severityLevel = SeverityLevel.NORMAL
            )
        }

        // Дефолтний сценарій для лютеїнової фази без критичного спаду
        if (effectivePhase == CyclePhase.LUTEAL) {
            return EmpathyRadarData(
                statusTitle = "Лютеїнова фаза (емоційна опора)",
                adviceText = "Гормональний фон чутливий до стресу. Прояви більше терпіння, підтримай теплими словами й не затівай побутових суперечок.",
                recommendedActions = listOf(
                    SupportAction(SupportActionType.TEA, "Заварити чай", "🫖"),
                    SupportAction(SupportActionType.MASSAGE, "Зробити масаж", "💆‍♀️"),
                    SupportAction(SupportActionType.HUG, "Обійняти", "🫂")
                ),
                severityLevel = SeverityLevel.NORMAL
            )
        }

        // Стандартний сценарій (фолікулярна фаза із середнім рівнем енергії)
        return EmpathyRadarData(
            statusTitle = "Спокійний ритм дня",
            adviceText = "Хороший момент для теплого спілкування, спільного відпочинку й планів на вечір.",
            recommendedActions = listOf(
                SupportAction(SupportActionType.WALK, "Прогулятися разом", "🚶‍♂️"),
                SupportAction(SupportActionType.HUG, "Сказати комплімент", "💬")
            ),
            severityLevel = SeverityLevel.NORMAL
        )
    }

    private fun resolveHeadlineAndTone(
        phase: CyclePhase,
        beacon: ActiveNeedBeacon?
    ): Pair<String, String> {
        if (beacon != null) {
            val noteSuffix = beacon.note?.takeIf { it.isNotBlank() }?.let { " • «$it»" } ?: ""
            return Pair(
                "${beacon.type.emoji} Партнерка просить: ${beacon.type.title}",
                "${beacon.type.subtitle}$noteSuffix"
            )
        }

        return when (phase) {
            CyclePhase.MENSTRUAL -> Pair(
                "Період менструації: турбота, тепло й спокій 🌸",
                "Організм витрачає багато ресурсів. Больовий поріг знижений, можливі спазми й занепад сил."
            )
            CyclePhase.FOLLICULAR -> Pair(
                "Фолікулярна фаза: піднесення енергії та сил 🌿",
                "Зростаючий рівень естрогену. Чудовий настрій, запас бадьорості й відкритість до спільних планів."
            )
            CyclePhase.OVULATORY -> Pair(
                "Овуляторна фаза: пік натхнення й романтики ✨",
                "Пік фертильності та відкритості. Час емоційної близькості, побачень і яскравих вражень."
            )
            CyclePhase.LUTEAL -> Pair(
                "Лютеїнова фаза: емоційна опора й затишок 🍫",
                "Спад прогестерону перед новим циклом. Підвищена чутливість до стресу, важлива турбота без критики."
            )
            CyclePhase.HORMONAL_PROTECTION -> Pair(
                "Гормональний захист (КОК): стабільний фон 💊",
                "Гормональний фон стабільний завдяки таблеткам. Фокус — на поточних подіях дня та симптомах."
            )
            CyclePhase.WITHDRAWAL_BLEEDING -> Pair(
                "Кровотеча відміни: м'яка підтримка 🌸",
                "Планова перерва приймання таблеток. Можливі тягнучі відчуття й помірна сонливість."
            )
            CyclePhase.DELAYED -> Pair(
                "Затримка циклу: спокій і чуйність ⏳",
                "Зсув звичного ритму. Невизначеність може створювати напругу, будь надійною опорою."
            )
        }
    }

    private fun createBeaconItems(
        beacon: ActiveNeedBeacon
    ): Pair<EmpathyActionItem, List<EmpathyActionItem>> {
        val type = beacon.type
        val primaryItem: EmpathyActionItem
        val companionItems = mutableListOf<EmpathyActionItem>()

        when (type) {
            BeaconType.CRAMPS_EMERGENCY -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_cramps_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.DO,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_cramps_buy",
                        text = "Купити знеболювальне або спазмолітик і трав'яний збір",
                        category = ActionCategory.BUY
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_cramps_avoid",
                        text = "Не змушувати рухатися, не знецінювати біль і не сперечатися",
                        category = ActionCategory.AVOID
                    )
                )
            }
            BeaconType.EMOTIONAL_SUPPORT -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_emotional_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.DO,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_emotional_buy",
                        text = "Купити улюблений десерт або гарячий напій",
                        category = ActionCategory.BUY
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_emotional_avoid",
                        text = "Не давати непрошених порад, не розпитувати й не сперечатися",
                        category = ActionCategory.AVOID
                    )
                )
            }
            BeaconType.BUY_PAINKILLER -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_painkiller_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.BUY,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_painkiller_do",
                        text = "Принести склянку свіжої води разом із таблеткою або ласощами",
                        category = ActionCategory.DO
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_painkiller_avoid",
                        text = "Не відкладати похід в аптеку або магазин",
                        category = ActionCategory.AVOID
                    )
                )
            }
            BeaconType.PICK_ME_UP -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_pickmeup_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.DO,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_pickmeup_buy",
                        text = "Купити пляшку води або перекус у дорогу",
                        category = ActionCategory.BUY
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_pickmeup_avoid",
                        text = "Не змушувати добиратися самостійно громадським транспортом",
                        category = ActionCategory.AVOID
                    )
                )
            }
            BeaconType.NEED_SILENCE -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_silence_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.AVOID,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_silence_do",
                        text = "Приглушити світло, прибрати джерела шуму й взяти побут на себе",
                        category = ActionCategory.DO
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_silence_buy",
                        text = "Замовити готову їжу, щоб позбавити її від домашніх справ",
                        category = ActionCategory.BUY
                    )
                )
            }
            BeaconType.HUG_ME -> {
                primaryItem = EmpathyActionItem(
                    id = "beacon_hug_primary",
                    text = type.defaultActionTitle,
                    category = ActionCategory.DO,
                    isCrucial = true
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_hug_buy",
                        text = "Купити щось затишне або смачне до спільного вечора",
                        category = ActionCategory.BUY
                    )
                )
                companionItems.add(
                    EmpathyActionItem(
                        id = "beacon_hug_avoid",
                        text = "Не відволікатися на смартфон і не поспішати йти",
                        category = ActionCategory.AVOID
                    )
                )
            }
        }

        return Pair(primaryItem, companionItems)
    }

    private fun createSymptomItems(symptoms: List<String>): List<EmpathyActionItem> {
        val items = mutableListOf<EmpathyActionItem>()
        val normalized = symptoms.map { it.lowercase().trim() }

        // Спазми й біль у животі
        if (normalized.any { s -> s.contains("спазм") || s.contains("живіт") || s.contains("бол") || s.contains("тягне") || s.contains("поперек") }) {
            items.add(
                EmpathyActionItem(
                    id = "symptom_cramps_buy",
                    text = "Купити спазмолітик (дротаверин або ібупрофен за домовленістю) і ромашковий чай",
                    category = ActionCategory.BUY
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "symptom_cramps_do",
                    text = "Налити теплу грілку (не гарячу!) і простежити, щоб не мерзли ноги",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "symptom_cramps_avoid",
                    text = "Не пропонувати інтенсивну фізичну активність або довгі піші прогулянки",
                    category = ActionCategory.AVOID
                )
            )
        }

        // Занепад сил і сонливість
        if (normalized.any { s -> s.contains("втом") || s.contains("сонлив") || s.contains("слаб") || s.contains("занепад") || s.contains("сил нема") }) {
            items.add(
                EmpathyActionItem(
                    id = "symptom_fatigue_do",
                    text = "Взяти на себе побутові питання (миття посуду, замовлення або приготування вечері)",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "symptom_fatigue_avoid",
                    text = "Не планувати гучних зустрічей із друзями, не навантажувати складними побутовими рішеннями",
                    category = ActionCategory.AVOID
                )
            )
        }

        // Перепади настрою й дратівливість
        if (normalized.any { s -> s.contains("роздрат") || s.contains("настр") || s.contains("сльоз") || s.contains("плач") || s.contains("пмс") || s.contains("тривог") }) {
            items.add(
                EmpathyActionItem(
                    id = "symptom_mood_do",
                    text = "Проявляти спокій, підтверджувати її емоції («Я розумію, що ти втомилася»)",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "symptom_mood_avoid",
                    text = "Не вступати в суперечки, не використовувати фрази «Це через місячні?», не знецінювати реакції",
                    category = ActionCategory.AVOID
                )
            )
        }

        // Головний біль і мігрень
        if (normalized.any { s -> s.contains("голов") || s.contains("мігрен") }) {
            items.add(
                EmpathyActionItem(
                    id = "symptom_headache_do",
                    text = "Приглушити яскраве світло в кімнаті, провітрити й запропонувати склянку прохолодної води",
                    category = ActionCategory.DO
                )
            )
            items.add(
                EmpathyActionItem(
                    id = "symptom_headache_avoid",
                    text = "Не вмикати гучні відео або музику поруч, дати відпочити в тиші",
                    category = ActionCategory.AVOID
                )
            )
        }

        return items
    }

    private fun createPhaseItems(phase: CyclePhase): List<EmpathyActionItem> {
        return when (phase) {
            CyclePhase.MENSTRUAL -> listOf(
                EmpathyActionItem(
                    id = "phase_menstrual_buy",
                    text = "Купити темний шоколад, трав'яний чай або легкі десерти",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_menstrual_do",
                    text = "Укутати пледом, запропонувати грілку й звільнити від домашніх обов'язків",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_menstrual_avoid",
                    text = "Не планувати довгих походів магазинами й гучних вечірок",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.FOLLICULAR -> listOf(
                EmpathyActionItem(
                    id = "phase_follicular_buy",
                    text = "Купити квіти без приводу або квитки на спільний захід",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_follicular_do",
                    text = "Ідеальний момент для побачень, подорожей, активного відпочинку та спільних планів",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_follicular_avoid",
                    text = "Не скасовувати її плани й не знецінювати ініціативу",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.OVULATORY -> listOf(
                EmpathyActionItem(
                    id = "phase_ovulatory_buy",
                    text = "Купити гарний букет або квитки в кіно/ресторан",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_ovulatory_do",
                    text = "Влаштувати романтичний вечір, побачення або несподіваний приємний сюрприз",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_ovulatory_avoid",
                    text = "Не переносити романтичний вечір на «потім» і не відволікатися на телефон",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.LUTEAL -> listOf(
                EmpathyActionItem(
                    id = "phase_luteal_buy",
                    text = "Купити улюблені солодощі, ягоди або розслаблювальний трав'яний збір",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_luteal_do",
                    text = "Проявляти максимальне терпіння, обійняти й приготувати улюблений чай",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_luteal_avoid",
                    text = "Не затівати побутових суперечок, не критикувати й ніколи не казати «Це в тебе ПМС?»",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.HORMONAL_PROTECTION -> listOf(
                EmpathyActionItem(
                    id = "phase_kok_buy",
                    text = "Купити улюблену каву або ласощі дорогою додому",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_kok_do",
                    text = "Спитати, як минув день, провести спокійний затишний вечір разом",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_kok_avoid",
                    text = "Не нагадувати про таблетку наполегливо, якщо вона про це не просила",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.WITHDRAWAL_BLEEDING -> listOf(
                EmpathyActionItem(
                    id = "phase_withdrawal_buy",
                    text = "Купити трав'яний або ромашковий чай, улюблений десерт",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_withdrawal_do",
                    text = "Створити затишну домашню атмосферу й дати спокійно виспатися",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_withdrawal_avoid",
                    text = "Не перевантажувати побутом і важкими тренуваннями",
                    category = ActionCategory.AVOID
                )
            )
            CyclePhase.DELAYED -> listOf(
                EmpathyActionItem(
                    id = "phase_delayed_buy",
                    text = "Купити улюблені смаколики або заспокійливий ромашковий чай",
                    category = ActionCategory.BUY
                ),
                EmpathyActionItem(
                    id = "phase_delayed_do",
                    text = "Бути надійною опорою й проявляти щире співчуття та спокій",
                    category = ActionCategory.DO
                ),
                EmpathyActionItem(
                    id = "phase_delayed_avoid",
                    text = "Не нагнітати тривогу й не розпитувати наполегливо про причини затримки",
                    category = ActionCategory.AVOID
                )
            )
        }
    }
}
