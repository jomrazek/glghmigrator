package org.jboss.pnc.glghmigrator.utis;

import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.TransportHttp;
import org.gitlab4j.api.models.Project;
import org.kohsuke.github.GHRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.jboss.pnc.glghmigrator.Migrator.addToLongCloneProjects;

public class Utils {

    private static final Logger log = LoggerFactory.getLogger(Utils.class);

    public Git cloneGLWithGitProcess(Project project, String folderName, boolean longClone) {
        Process process = startCloningProcess(project.getSshUrlToRepo(),folderName);
        boolean finished = false;
        try {
            if (longClone) {
                finished = process.waitFor(3, TimeUnit.HOURS);
            } else {
                finished = process.waitFor(2, TimeUnit.MINUTES);
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        if (!finished) {
            process.destroyForcibly();
            log.warn("Thread run for more than 3 minutes");
            File folder = new File(folderName);
            if (folder.exists()) {
                try {
                    FileUtils.deleteDirectory(folder);
                } catch (IOException ex) {
                    log.error("Cannot delete folder {}", ex.getMessage());
                }
            }
            log.info("Putting project {} into long clone. ", project.getPathWithNamespace());
            if (!longClone) {
                addToLongCloneProjects(project);
            } else {
                log.error("Cannot clone project: {}", project.getHttpUrlToRepo());
            }
        } else {
            return loadGitRepo(folderName);
        }
        return null;
    }

    public Git cloneGHWithGitProcess(GHRepository repository,String folderName) {
        Process process = startCloningProcess(repository.getHtmlUrl().toString(),folderName);
        boolean finished = false;
        try {
                finished = process.waitFor(3, TimeUnit.HOURS);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        if (!finished) {
            process.destroyForcibly();
        } else {
            return loadGitRepo(folderName);
        }
        return null;
    }

    private Git loadGitRepo(String folderName) {
            Git git = null;
            try {
                git = Git.open(new File(folderName));
            } catch (IOException e) {
                log.error("Cannot open git repository {} ... {}", folderName, e.getMessage());
            }
            return git;
    }

    private Process startCloningProcess(String repoUrl, String folderName) {
        Process process = null;
        try {
            process = new ProcessBuilder("git", "clone", "--mirror", repoUrl, folderName)
                    .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                    .start();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return process;
    }


    /**
     * Initial clone method with jgit
     *
     * @param project
     * @param folderName
     * @return
     * @throws GitAPIException
     */
    public Git cloneWithJgit(Project project, String folderName) throws GitAPIException {
        Git git = Git.cloneRepository().setURI(project.getHttpUrlToRepo()).setDirectory(new File(folderName)).setTransportConfigCallback(transport -> {
            if (transport instanceof TransportHttp) {
                ((TransportHttp) transport).setTimeout(60); // 60 seconds
            }
        }).call();
        return git;
    }

    public boolean isRepoEmpty( Git git) {
        try {
            if (git.getRepository().resolve("HEAD") != null) {
                log.debug("Repo {} not empty.", git.getRepository().getIdentifier());
                return false;
            }
        } catch (IOException e) {
            log.debug("Failed to resolve HEAD, continuing {}", e.getMessage());
        }
        boolean isEmpty = true;
        int branchCount = 0;
        int tagCount = 0;
        log.debug("Checking commits,branch,tags. On repo {}", git.getRepository().getIdentifier());
        try {
            log.debug("Repo {} getting branches", git.getRepository().getIdentifier());
            branchCount = git.branchList().call().size();
            log.debug("Repo {} getting tags", git.getRepository().getIdentifier());
            tagCount = git.tagList().call().size();
        } catch (GitAPIException e) {
            throw new RuntimeException(e);
        }
        if (tagCount > 0 || branchCount > 0) {
            isEmpty = false;
        }
        log.debug("Repo {} is empty: {}. Tags: {}. Branches: {}", git.getRepository().getIdentifier(), isEmpty, tagCount, branchCount);
        return isEmpty;
    }
}
