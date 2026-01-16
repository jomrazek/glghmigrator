package org.jboss.pnc.glghmigrator.utis;

import org.gitlab4j.api.models.Project;
import org.kohsuke.github.GHRepository;

public class Repository {

    long id;

    Project glRepo;

    GHRepository ghRepo;

    public Repository(Project project) {
        this.id = project.getId();
        this.glRepo = project;
    }

    @Override
    public String toString() {
        return "Repository{" +
                "id=" + id +
                ", glRepo=" + glRepo +
                ", ghRepo=" + ghRepo +
                '}';
    }

    public long getId() {
        return id;
    }

    public Project getGlRepo() {
        return glRepo;
    }

    public GHRepository getGhRepo() {
        return ghRepo;
    }

    public void setGhRepo(GHRepository ghRepo) {
        System.out.println("adding repo with url:" + ghRepo.getHtmlUrl().toString());
        this.ghRepo = ghRepo;
    }
}
