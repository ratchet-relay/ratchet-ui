package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.banner.AdminLoss;
import java.util.Optional;

/** The rights reads that took away a user's UI admin ({@code admin_lost}), one per user. */
public interface AdminLossRepository {

  /**
   * Records a loss, in place of the user's earlier one.
   *
   * @param loss the loss
   */
  void record(AdminLoss loss);

  /**
   * @param userId the user
   * @return the user's loss, if any
   */
  Optional<AdminLoss> find(long userId);

  /**
   * Deletes the user's loss.
   *
   * @param userId the user
   * @return whether there was one
   */
  boolean delete(long userId);
}
