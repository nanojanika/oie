package ee.nano.domain.usecase

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.sync.RemoteWriteRouter

class DeleteDiaryEntryUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val remoteWrites: RemoteWriteRouter,
) {

    suspend operator fun invoke(entry: DiaryEntry, targetUid: String?) {
        diaryEntries.deleteEntry(entry)
        remoteWrites.deleteDiaryEntryRemote(entry.id, targetUid)
    }
}
